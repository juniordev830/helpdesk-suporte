package br.junior.helpdesk;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class RelatorioHelpdeskTest {
    private CentralAtendimento novaCentral() {
        return new CentralAtendimento(
                Clock.fixed(Instant.parse("2026-11-06T12:00:00Z"), ZoneOffset.UTC),
                PoliticaSla.padrao());
    }

    @Test
    void geraRelatorioVazioSemDivisaoPorZero() {
        var texto = RelatorioHelpdesk.markdown(novaCentral(), LocalDate.of(2026, 11, 6));
        assertTrue(texto.contains("# Relatório de atendimento"));
        assertTrue(texto.contains("| Total | 0 |"));
        assertTrue(texto.contains("Nenhum chamado vencido"));
        assertTrue(texto.contains("Nenhum responsável atribuído"));
    }

    @Test
    void listaVencidosPorPrioridadeEData() {
        var central = novaCentral();
        central.abrir("Servidor parado", Chamado.Prioridade.CRITICA,
                "Não responde", "Infraestrutura", "Ana");
        central.abrir("Nova conta", Chamado.Prioridade.BAIXA,
                "Acesso solicitado", "Identidade", "Bia");
        var texto = RelatorioHelpdesk.markdown(central, LocalDate.of(2026, 11, 7));
        assertTrue(texto.contains("| Total | 2 |"));
        assertTrue(texto.contains("| Vencidos | 1 |"));
        assertTrue(texto.contains("Servidor parado"));
        assertTrue(texto.contains("Infraestrutura: 1"));
        assertFalse(texto.contains("| 2 | Nova conta |"));
    }

    @Test
    void protegeMarkdownContraTabelaInjetada() {
        var central = novaCentral();
        central.abrir("Falha | <script>", Chamado.Prioridade.CRITICA,
                "Descrição", "Rede|VPN", "Ana");
        var texto = RelatorioHelpdesk.markdown(central, LocalDate.of(2026, 11, 7));
        assertTrue(texto.contains("Falha \\| &lt;script&gt;"));
        assertTrue(texto.contains("Rede\\|VPN"));
        assertFalse(texto.contains("<script>"));
    }

    @Test
    void apresentaLinksImagensEFormatacaoComoTextoLiteral() {
        var central = novaCentral();
        var detalhe = central.abrir("![imagem](https://example.invalid/fixture)", Chamado.Prioridade.CRITICA,
                "Descrição fictícia", "[Rede](https://example.invalid/rede)", "Autor fictício");
        central.atribuir(detalhe.chamado().id(), "**Equipe** &lt;exemplo&gt;", "Autor fictício");
        var texto = RelatorioHelpdesk.markdown(central, LocalDate.of(2026, 11, 6));
        assertTrue(texto.contains("\\!\\[imagem\\]\\(https://example.invalid/fixture\\)"));
        assertTrue(texto.contains("\\[Rede\\]\\(https://example.invalid/rede\\)"));
        assertTrue(texto.contains("\\*\\*Equipe\\*\\* &amp;lt;exemplo&amp;gt;"));
        assertFalse(texto.contains("![imagem]("));
        assertFalse(texto.contains("[Rede]("));
        assertEquals("![imagem](https://example.invalid/fixture)", central.consultar(detalhe.chamado().id()).chamado().titulo());
    }

    @Test
    void relatorioNaoEmiteControlesDeTerminalOuDirecionalidade() {
        var central = novaCentral();
        var detalhe = central.abrir("Falha \u001b[31m\u202eXYZ", Chamado.Prioridade.CRITICA,
                "Descrição fictícia", "Rede\u0085Fictícia", "Autor fictício");
        central.atribuir(detalhe.chamado().id(), "Equipe\u0007Fictícia", "Autor fictício");
        var antes = central.listar();
        var texto = RelatorioHelpdesk.markdown(central, LocalDate.of(2026, 11, 6));
        for (int codigo : new int[]{0x1b, 0x202e, 0x85, 7}) {
            assertFalse(texto.codePoints().anyMatch(ponto -> ponto == codigo));
            assertTrue(texto.contains(String.format("U+%04X", codigo)));
        }
        assertEquals(antes, central.listar()); // O relatório não modifica o cadastro.
        assertEquals("العربية 👩‍💻", RelatorioHelpdesk.escaparMarkdown("العربية 👩‍💻"));
    }

    @Test
    void resumoCompartilhavelOmiteCamposDosChamados() {
        var central = novaCentral();
        var a = central.abrir("TITULO_PRIVADO", Chamado.Prioridade.CRITICA,
                "DESCRICAO_PRIVADA", "CATEGORIA_PRIVADA", "AUTOR_PRIVADO");
        central.atribuir(a.chamado().id(), "RESPONSAVEL_PRIVADO", "AUTOR_PRIVADO");
        central.anotar(a.chamado().id(), "AUTOR_PRIVADO", "NOTA_PRIVADA");
        central.adicionarEtiqueta(a.chamado().id(), "tag_privada", "AUTOR_PRIVADO");
        central.abrir("OUTRO_TITULO", Chamado.Prioridade.ALTA, "Detalhe", "Rede", "Autor");
        var antes = central.listar();
        var texto = RelatorioHelpdesk.markdownResumo(central, LocalDate.of(2026, 11, 7));
        assertTrue(texto.contains("| Total | 2 |"));
        assertTrue(texto.contains("| Abertos | 1 |"));
        assertTrue(texto.contains("| Em atendimento | 1 |"));
        assertTrue(texto.contains("| Vencidos | 1 |"));
        assertTrue(texto.contains("| Próximos vencimentos (2 dias corridos) | 1 |"));
        assertTrue(texto.contains("- CRITICA: 1"));
        assertFalse(texto.contains("PRIVAD"));
        assertFalse(texto.contains("tag_privada"));
        assertFalse(texto.contains("OUTRO_TITULO"));
        assertFalse(texto.contains("| ID |"));
        assertEquals(antes, central.listar());
        assertTrue(RelatorioHelpdesk.markdownResumo(novaCentral(), LocalDate.of(2026, 11, 7))
                .contains("| Próximos vencimentos (2 dias corridos) | 0 |"));
    }

    @Test
    void preservaRelatorioComChamadoResolvido() {
        var central = novaCentral();
        var ticket = central.abrir("Servidor", Chamado.Prioridade.CRITICA,
                "Parado", "Rede", "Ana");
        central.atribuir(ticket.chamado().id(), "Bia", "Ana");
        central.resolver(ticket.chamado().id(), "Bia");
        var texto = RelatorioHelpdesk.markdown(central, LocalDate.of(2026, 11, 8));
        assertTrue(texto.contains("| Resolvidos | 1 |"));
        assertTrue(texto.contains("| Vencidos | 0 |"));
        assertTrue(texto.contains("Bia: 1"));
    }

    @Test
    void destacaChamadosComPrazoEmDoisDiasECamposEscapados() {
        var central = novaCentral();
        central.abrir("Vencido", Chamado.Prioridade.CRITICA,
                "Chamado urgente", "Rede", "João");
        central.abrir("VPN | <teste>", Chamado.Prioridade.ALTA,
                "Verificar acesso", "Rede", "João");
        central.abrir("Prazo distante", Chamado.Prioridade.BAIXA,
                "Retorno futuro", "Rede", "João");

        var texto = RelatorioHelpdesk.markdown(central, LocalDate.of(2026, 11, 7));
        var inicio = texto.indexOf("## Próximos vencimentos");
        var fim = texto.indexOf("## Chamados vencidos");
        assertTrue(inicio >= 0 && fim > inicio);
        var secao = texto.substring(inicio, fim);
        assertTrue(secao.contains("VPN \\| &lt;teste&gt;"));
        assertTrue(secao.contains("2026-11-09"));
        assertTrue(secao.contains("Não atribuído"));
        assertFalse(secao.contains("Prazo distante"));
        assertFalse(secao.contains("Vencido"));
        assertTrue(texto.substring(fim).contains("Vencido"));
    }

    @Test
    void naoMostraChamadosResolvidosNosProximosVencimentos() {
        var central = novaCentral();
        var chamado = central.abrir("Atendimento", Chamado.Prioridade.ALTA,
                "Análise", "Rede", "Ana");
        central.atribuir(chamado.chamado().id(), "Ana", "Gerente");
        central.resolver(chamado.chamado().id(), "Ana");
        var texto = RelatorioHelpdesk.markdown(central, LocalDate.of(2026, 11, 7));
        assertTrue(texto.contains("Nenhum chamado com vencimento iminente"));
    }

    @Test
    void rejeitaParametrosNulos() {
        assertThrows(NullPointerException.class, () ->
                RelatorioHelpdesk.markdown(null, LocalDate.now()));
        assertThrows(NullPointerException.class, () ->
                RelatorioHelpdesk.markdown(novaCentral(), null));
    }
    @Test
    void planejamentoPorPrioridadeDistinguePrazosSemExporChamados() {
        var central = novaCentral();
        central.abrir("PRIVADO1", Chamado.Prioridade.CRITICA, "Descrição", "Categoria", "Autor");
        central.abrir("PRIVADO2", Chamado.Prioridade.ALTA, "Descrição", "Categoria", "Autor");
        central.abrir("PRIVADO3", Chamado.Prioridade.MEDIA, "Descrição", "Categoria", "Autor");
        central.abrir("PRIVADO4", Chamado.Prioridade.BAIXA, "Descrição", "Categoria", "Autor");
        var resolvido = central.abrir("PRIVADO5", Chamado.Prioridade.ALTA, "Descrição", "Categoria", "Autor");
        central.atribuir(resolvido.chamado().id(), "PRIVADO6", "Autor");
        central.resolver(resolvido.chamado().id(), "Autor");
        var antes = central.listar();
        var hoje = LocalDate.of(2026, 11, 9);
        var resumo = central.resumoPrazos(hoje, 2);
        assertEquals(new CentralAtendimento.Prazos(1, 0, 0, 0), resumo.get(Chamado.Prioridade.CRITICA));
        assertEquals(new CentralAtendimento.Prazos(0, 1, 0, 0), resumo.get(Chamado.Prioridade.ALTA));
        assertEquals(new CentralAtendimento.Prazos(0, 0, 1, 0), resumo.get(Chamado.Prioridade.MEDIA));
        assertEquals(new CentralAtendimento.Prazos(0, 0, 0, 1), resumo.get(Chamado.Prioridade.BAIXA));
        assertThrows(UnsupportedOperationException.class, resumo::clear);
        var texto = RelatorioHelpdesk.markdownPrazos(central, hoje, 2);
        assertTrue(texto.contains("| ALTA | 0 | 1 | 0 | 0 |"));
        assertFalse(texto.contains("PRIVADO"));
        assertEquals(antes, central.listar());
    }

    @Test
    void planejamentoAceitaJanelaZeroERejeitaJanelaInvalida() {
        var central = novaCentral();
        central.abrir("Fictício", Chamado.Prioridade.ALTA, "Descrição", "Categoria", "Autor");
        var hoje = LocalDate.of(2026, 11, 6);
        assertEquals(new CentralAtendimento.Prazos(0, 0, 0, 1),
                central.resumoPrazos(hoje, 0).get(Chamado.Prioridade.ALTA));
        assertEquals(4, novaCentral().resumoPrazos(hoje, 0).size());
        assertThrows(IllegalArgumentException.class, () -> central.resumoPrazos(hoje, -1));
        assertThrows(IllegalArgumentException.class, () -> central.resumoPrazos(hoje, 366));
        assertThrows(NullPointerException.class, () -> central.resumoPrazos(null, 2));
    }
}
