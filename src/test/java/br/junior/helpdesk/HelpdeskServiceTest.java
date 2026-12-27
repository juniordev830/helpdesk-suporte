package br.junior.helpdesk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

class HelpdeskServiceTest {
    @Test
    void aberturaInvalidaNaoConsomeIdentificador() {
        var service = new HelpdeskService();
        var prazo = LocalDate.of(2026, 11, 2);
        var primeiro = service.abrir("Chamado fictício A", Chamado.Prioridade.ALTA, prazo);

        assertThrows(IllegalArgumentException.class,
                () -> service.abrir(" ", Chamado.Prioridade.MEDIA, prazo));
        assertThrows(NullPointerException.class,
                () -> service.abrir("Chamado inválido", null, prazo));
        assertEquals(List.of(primeiro), service.listar());
        assertEquals(primeiro.id() + 1,
                service.abrir("Chamado fictício B", Chamado.Prioridade.MEDIA, prazo).id());
    }

    @Test
    void camposVaziosDepoisDeTrimNaoCriamEstadoInconsistente() {
        var service = new HelpdeskService();
        var prazo = LocalDate.of(2026, 11, 2);
        var invalido = "\u0000 \u0007";
        assertThrows(IllegalArgumentException.class, () -> service.abrir(invalido, Chamado.Prioridade.MEDIA, prazo));
        assertTrue(service.listar().isEmpty());
        var chamado = service.abrir("Fictício", Chamado.Prioridade.MEDIA, prazo);
        assertEquals(1, chamado.id());
        assertThrows(IllegalArgumentException.class, () -> service.atribuir(chamado.id(), invalido));
        assertEquals(List.of(chamado), service.listar());
    }

    @Test
    void acompanhaResponsavelStatusEPrazo() {
        var service = new HelpdeskService();
        var chamado = service.abrir("VPN indisponível", Chamado.Prioridade.ALTA, LocalDate.of(2026, 11, 2));

        assertEquals(1, service.vencidos(LocalDate.of(2026, 11, 3)).size());
        service.atribuir(chamado.id(), "Ana");
        service.resolver(chamado.id());

        assertEquals(Chamado.Status.RESOLVIDO, service.listar().get(0).status());
        assertTrue(service.vencidos(LocalDate.of(2026, 11, 3)).isEmpty());
    }

    @Test
    void listagemPreservaOEstadoNoInstanteDaConsulta() {
        var service = new HelpdeskService();
        var prazo = LocalDate.of(2026, 11, 2);
        var primeiro = service.abrir("Chamado fictício A", Chamado.Prioridade.ALTA, prazo);
        var consulta = service.listar();
        var iterator = consulta.iterator();
        var atribuido = service.atribuir(primeiro.id(), "Pessoa fictícia");
        var segundo = service.abrir("Chamado fictício B", Chamado.Prioridade.MEDIA, prazo);

        assertEquals(List.of(primeiro), consulta);
        assertEquals(primeiro, iterator.next());
        assertEquals(List.of(atribuido, segundo), service.listar());
        assertThrows(UnsupportedOperationException.class, consulta::clear);
    }

    @Test
    void exigeResponsavelParaResolver() {
        var service = new HelpdeskService();
        var chamado = service.abrir("Acesso bloqueado", Chamado.Prioridade.MEDIA, LocalDate.of(2026, 11, 10));
        assertThrows(IllegalStateException.class, () -> service.resolver(chamado.id()));
    }
}
