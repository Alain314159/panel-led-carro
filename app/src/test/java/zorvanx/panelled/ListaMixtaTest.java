package zorvanx.panelled;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Lista mezclada en bucle (1.4): compatibilidad, orden, pausa, persistencia. */
class ListaMixtaTest {

    // ---------- Compatibilidad con el formato de la 1.3 ----------

    @Test
    void leeFormatoViejoYLoVuelveAEscribirIgual() {
        ListaMixta lista = ListaMixta.desdeTexto("1,3,5", 6);
        assertEquals(3, lista.total());
        assertEquals(ListaMixta.Tipo.MENSAJE, lista.elementoEn(0).tipo());
        assertEquals(1, lista.elementoEn(0).numeroMensaje());
        assertEquals(3, lista.elementoEn(1).numeroMensaje());
        assertEquals(5, lista.elementoEn(2).numeroMensaje());
        assertEquals(6, lista.segundos());
        // Sin mezcla, se sigue guardando como siempre: "1,3,5".
        assertEquals("1,3,5", lista.aTexto());
    }

    @Test
    void formatoViejoCorruptoSeIgnoraComoAntes() {
        ListaMixta lista = ListaMixta.desdeTexto("2,x,99,2,4,0", 999);
        assertEquals("2,4", lista.aTexto());
        assertEquals(ListaReproduccion.SEGUNDOS_MAX, lista.segundos());
        assertTrue(ListaMixta.desdeTexto(null, 6).vacia());
        assertTrue(ListaMixta.desdeTexto("", 6).vacia());
        assertEquals("", new ListaMixta().aTexto());
    }

    @Test
    void puenteConListaReproduccion() {
        ListaReproduccion vieja = ListaReproduccion.desdeTexto("3,1,5", 8);
        ListaMixta mixta = ListaMixta.desdeListaReproduccion(vieja);
        assertEquals("3,1,5", mixta.aTexto());
        assertEquals(8, mixta.segundos());

        mixta.anadir(ListaMixta.Elemento.animacion("corazon"));
        ListaReproduccion vuelta = mixta.aListaReproduccion();
        assertEquals("3,1,5", vuelta.aTexto()); // la animación no cabe ahí
        assertEquals(8, vuelta.segundos());
    }

    // ---------- Mezcla y persistencia ida y vuelta ----------

    @Test
    void mezclaPersisteIdaYVuelta() {
        ListaMixta lista = new ListaMixta();
        lista.setSegundos(7);
        lista.anadir(ListaMixta.Elemento.mensaje(1));
        lista.anadir(ListaMixta.Elemento.animacion("corazon"));
        lista.anadir(ListaMixta.Elemento.gifTexto("olas"));
        lista.anadir(ListaMixta.Elemento.gifTexto("olas", "¡HOLA; MUNDO!"));
        lista.anadir(ListaMixta.Elemento.mensaje(3).conSegundos(10));

        String guardado = lista.aTexto();
        assertTrue(guardado.startsWith("v2:"), guardado);

        ListaMixta cargada = ListaMixta.desdeTexto(guardado, lista.segundos());
        assertEquals(lista.elementos(), cargada.elementos());
        assertEquals(7, cargada.segundos());
        assertEquals(guardado, cargada.aTexto());
        // El texto del editor sobrevive con acentos y separadores.
        assertEquals("¡HOLA; MUNDO!", cargada.elementoEn(3).texto());
        assertNull(cargada.elementoEn(2).texto());
        assertEquals(10, cargada.segundosDe(cargada.elementoEn(4)));
        assertEquals(7, cargada.segundosDe(cargada.elementoEn(0)));
    }

    @Test
    void imagenYDibujoSonSoloSesion() {
        ListaMixta lista = new ListaMixta();
        lista.anadir(ListaMixta.Elemento.mensaje(2));
        lista.anadir(ListaMixta.Elemento.imagen("foto-actual"));
        lista.anadir(ListaMixta.Elemento.dibujo("dibujo-actual"));
        assertTrue(lista.hayDeSesion());
        assertEquals(1, lista.totalPersistentes());
        assertFalse(lista.elementoEn(1).esPersistente());
        assertTrue(lista.elementoEn(1).esDeSesion());

        // Al guardar solo queda el mensaje, en formato viejo.
        assertEquals("2", lista.aTexto());
        ListaMixta cargada = ListaMixta.desdeTexto(lista.aTexto(), 6);
        assertEquals(1, cargada.total());
        assertFalse(cargada.hayDeSesion());

        // Si en preferencias aparecieran tokens i:/d:, se ignoran.
        ListaMixta rara = ListaMixta.desdeTexto("v2:m1;i:foto;d:dibujo;a:olas", 6);
        assertEquals(2, rara.total());
        assertEquals(ListaMixta.Tipo.ANIMACION, rara.elementoEn(1).tipo());
    }

    @Test
    void repetidosYSegundosPropiosUsanV2() {
        ListaMixta lista = new ListaMixta();
        lista.anadir(ListaMixta.Elemento.mensaje(1));
        lista.anadir(ListaMixta.Elemento.mensaje(1).conSegundos(3));
        assertEquals("v2:m1;m1@3", lista.aTexto());
        ListaMixta cargada = ListaMixta.desdeTexto(lista.aTexto(), 6);
        assertEquals(lista.elementos(), cargada.elementos());

        // Segundos propios recortados a 2..60; 0 = global.
        assertEquals(2, ListaMixta.Elemento.mensaje(1).conSegundos(1)
                .segundosPropios());
        assertEquals(60, ListaMixta.Elemento.mensaje(1).conSegundos(999)
                .segundosPropios());
        assertEquals(0, ListaMixta.Elemento.mensaje(1).conSegundos(0)
                .segundosPropios());
    }

    @Test
    void v2CorruptoSeIgnoraPorTrozos() {
        ListaMixta lista = ListaMixta.desdeTexto(
                "v2:m1;basura;a:;g:olas;m99;m3@x;a:corazon@5", 6);
        assertEquals(3, lista.total());
        assertEquals(1, lista.elementoEn(0).numeroMensaje());
        assertEquals(ListaMixta.Tipo.GIF_TEXTO, lista.elementoEn(1).tipo());
        assertEquals(5, lista.elementoEn(2).segundosPropios());
    }

    @Test
    void idsYMensajesInvalidosSeRechazan() {
        assertThrows(IllegalArgumentException.class,
                () -> ListaMixta.Elemento.mensaje(0));
        assertThrows(IllegalArgumentException.class,
                () -> ListaMixta.Elemento.mensaje(10));
        assertThrows(IllegalArgumentException.class,
                () -> ListaMixta.Elemento.animacion("con espacios"));
        assertThrows(IllegalArgumentException.class,
                () -> ListaMixta.Elemento.gifTexto(""));
        assertThrows(IllegalArgumentException.class,
                () -> new ListaMixta().anadir(null));
    }

    // ---------- Orden y edición ----------

    @Test
    void ordenAlternarMoverYQuitar() {
        ListaMixta lista = new ListaMixta();
        assertTrue(lista.alternarMensaje(3));
        assertTrue(lista.alternarMensaje(1));
        lista.anadir(ListaMixta.Elemento.animacion("olas"));
        assertEquals(1, lista.posicionDeMensaje(3));
        assertEquals(2, lista.posicionDeMensaje(1));
        assertEquals(0, lista.posicionDeMensaje(2));

        assertTrue(lista.mover(2, 0)); // la animación pasa primera
        assertEquals(ListaMixta.Tipo.ANIMACION, lista.elementoEn(0).tipo());
        assertFalse(lista.mover(0, 99));

        assertFalse(lista.alternarMensaje(3)); // desmarcar quita el 3
        assertFalse(lista.contieneMensaje(3));
        assertEquals(2, lista.total());

        ListaMixta.Elemento quitado = lista.quitarEn(0);
        assertEquals(ListaMixta.Tipo.ANIMACION, quitado.tipo());
        assertEquals("1", lista.aTexto());
    }

    @Test
    void topeDeElementos() {
        ListaMixta lista = new ListaMixta();
        for (int i = 0; i < ListaMixta.MAX_ELEMENTOS; i++) {
            assertTrue(lista.anadir(ListaMixta.Elemento.animacion("a" + i)));
        }
        assertFalse(lista.anadir(ListaMixta.Elemento.mensaje(1)));
        assertEquals(ListaMixta.MAX_ELEMENTOS, lista.total());
    }

    // ---------- Reproducción: bucle, pausa, parada ----------

    @Test
    void bucleMezcladoPausaYParada() {
        ListaMixta lista = ListaMixta.desdeTexto("v2:m2;a:corazon;g:olas", 5);
        assertNull(lista.actual());
        assertEquals(-1, lista.posicionActual());
        assertEquals(2, lista.iniciar().numeroMensaje());
        assertEquals(ListaMixta.Tipo.ANIMACION, lista.siguiente().tipo());
        assertEquals(ListaMixta.Tipo.GIF_TEXTO, lista.siguiente().tipo());
        assertEquals(2, lista.siguiente().numeroMensaje()); // vuelve al principio
        assertEquals(0, lista.posicionActual());

        lista.pausar();
        assertTrue(lista.pausada());
        assertEquals(2, lista.actual().numeroMensaje());
        lista.seguir();
        assertFalse(lista.pausada());

        lista.parar();
        assertFalse(lista.sonando());
        assertNull(lista.actual());
        assertNull(lista.siguiente());
    }

    @Test
    void vaciaNoArrancaYSegundosActual() {
        ListaMixta lista = new ListaMixta();
        lista.setSegundos(9);
        assertNull(lista.iniciar());
        assertFalse(lista.sonando());
        assertEquals(9, lista.segundosActual());

        lista.anadir(ListaMixta.Elemento.mensaje(1).conSegundos(4));
        lista.anadir(ListaMixta.Elemento.mensaje(2));
        lista.iniciar();
        assertEquals(4, lista.segundosActual());
        lista.siguiente();
        assertEquals(9, lista.segundosActual()); // el segundo usa el global
    }

    @Test
    void quitarElActualSigueConElSiguiente() {
        ListaMixta lista = ListaMixta.desdeTexto("1,2,3", 6);
        lista.iniciar();
        lista.siguiente(); // suena el 2
        lista.quitarEn(1);
        assertEquals(3, lista.actual().numeroMensaje());
        lista.quitarEn(1); // quita el 3, que era el último: vuelve al 1
        assertEquals(1, lista.actual().numeroMensaje());
        lista.quitarEn(0); // se queda vacía: para
        assertFalse(lista.sonando());
        assertNull(lista.actual());
    }

    @Test
    void desmarcarMensajeAnteriorNoPierdeElActual() {
        ListaMixta lista = new ListaMixta();
        lista.alternarMensaje(1);
        lista.alternarMensaje(2);
        lista.anadir(ListaMixta.Elemento.animacion("olas"));
        lista.anadir(ListaMixta.Elemento.animacion("corazon"));
        lista.iniciar();
        lista.siguiente();
        lista.siguiente(); // suena "olas"
        lista.alternarMensaje(1); // sale un elemento anterior al actual
        assertEquals("olas", lista.actual().id());
        lista.alternarMensaje(2);
        assertEquals("olas", lista.actual().id());
    }

    @Test
    void moverDuranteLaReproduccionConservaElActual() {
        ListaMixta lista = ListaMixta.desdeTexto("1,2,3", 6);
        lista.iniciar();
        lista.siguiente(); // suena el 2
        lista.mover(0, 2); // orden 2,3,1
        assertEquals(2, lista.actual().numeroMensaje());
        assertEquals(3, lista.siguiente().numeroMensaje());
        lista.mover(2, 0); // orden 1,2,3; suena el 3
        assertEquals(3, lista.actual().numeroMensaje());
    }
}
