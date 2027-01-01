package br.junior.helpdesk;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CentralAtendimentoTest {
    private static final Instant INSTANTE = Instant.parse("2026-11-06T12:00:00Z");
    private static final LocalDate SEXTA = LocalDate.of(2026, 11, 6);
    private CentralAtendimento central;

    @BeforeEach
    void preparar() {
        central = new CentralAtendimento(Clock.fixed(INSTANTE, ZoneOffset.UTC),
                PoliticaSla.padrao());
    }

    private CentralAtendimento.Detalhe abrir(String titulo, Chamado.Prioridade prioridade) {
        return central.abrir(titulo, prioridade, "Descrição do chamado", "Acesso", "Solicitante");
    }

    private static final class RelogioFalhavel extends Clock {
        private boolean falhar;
        private int leituras;
        private Instant agora = INSTANTE;
        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zona) {
            throw new UnsupportedOperationException();
        }
        @Override public Instant instant() {
            leituras++;
            if (falhar) throw new IllegalStateException("Relógio indisponível");
            return agora;
        }
    }

    @Test
    void aberturaUsaMesmoInstanteParaDataEAuditoria() {
        var relogio = new RelogioFalhavel();
        central = new CentralAtendimento(relogio, PoliticaSla.padrao());
        var detalhe = abrir("Chamado fictício", Chamado.Prioridade.ALTA);
        assertEquals(1, relogio.leituras);
        assertEquals(SEXTA, detalhe.abertura());
        assertEquals(INSTANTE, detalhe.ultimaAlteracao());
    }

    @Test
    void falhaNoRelogioNaoDeixaAlteracoesSemAuditoria() {
        var relogio = new RelogioFalhavel();
        central = new CentralAtendimento(relogio, PoliticaSla.padrao());
        var id = abrir("Chamado fictício", Chamado.Prioridade.ALTA).chamado().id();
        central.atribuir(id, "Pessoa fictícia", "Operador");
        central.adicionarEtiqueta(id, "rede", "Operador");
        var antes = central.consultar(id);
        relogio.falhar = true;
        for (var operacao : List.<Runnable>of(
                () -> central.atribuir(id, "Outra pessoa", "Operador"),
                () -> central.resolver(id, "Operador"),
                () -> central.adicionarEtiqueta(id, "outro", "Operador"),
                () -> central.removerEtiqueta(id, "rede", "Operador"),
                () -> central.alterarCategoria(id, "Outra", "Operador"),
                () -> central.anotar(id, "Operador", "Nota fictícia"))) {
            assertThrows(IllegalStateException.class, operacao::run);
            assertEquals(antes, central.consultar(id));
        }
        // Operações idempotentes não precisam registrar um novo evento.
        assertEquals(antes, central.adicionarEtiqueta(id, "rede", "Operador"));
        assertEquals(antes, central.removerEtiqueta(id, "ausente", "Operador"));
        assertEquals(antes, central.alterarCategoria(id, "Acesso", "Operador"));
        relogio.falhar = false;
        central.resolver(id, "Operador");
        assertEquals(antes.quantidadeEventos() + 1, central.auditoria(id).size());
        relogio.falhar = true;
        assertEquals(Chamado.Status.RESOLVIDO, central.resolver(id, "Operador").chamado().status());
    }

    @Test
    void relogioRetrocedidoNaoDesordenaHistoricoNemAlteraChamado() {
        var relogio = new RelogioFalhavel();
        central = new CentralAtendimento(relogio, PoliticaSla.padrao());
        var id = abrir("Chamado fictício", Chamado.Prioridade.ALTA).chamado().id();
        relogio.agora = INSTANTE.plusSeconds(60);
        central.atribuir(id, "Pessoa fictícia", "Operador");
        central.adicionarEtiqueta(id, "rede", "Operador");
        var antes = central.consultar(id);

        relogio.agora = INSTANTE.plusSeconds(59);
        for (var operacao : List.<Runnable>of(
                () -> central.atribuir(id, "Outra pessoa", "Operador"),
                () -> central.resolver(id, "Operador"),
                () -> central.adicionarEtiqueta(id, "outro", "Operador"),
                () -> central.removerEtiqueta(id, "rede", "Operador"),
                () -> central.alterarCategoria(id, "Outra", "Operador"),
                () -> central.anotar(id, "Operador", "Nota fictícia"))) {
            assertThrows(IllegalStateException.class, operacao::run);
            assertEquals(antes, central.consultar(id));
            assertEquals(antes.historico(), central.auditoria(id));
        }
        // No-op operations retain their existing idempotent behavior.
        assertEquals(antes, central.adicionarEtiqueta(id, "rede", "Operador"));
        assertEquals(antes, central.removerEtiqueta(id, "ausente", "Operador"));
        assertEquals(antes, central.alterarCategoria(id, "Acesso", "Operador"));
        relogio.agora = INSTANTE.plusSeconds(60);
        assertEquals(antes.quantidadeEventos() + 1,
                central.anotar(id, "Operador", "Mesmo instante").quantidadeEventos());
        relogio.agora = INSTANTE.plusSeconds(61);
        var depois = central.resolver(id, "Operador");
        assertEquals(relogio.agora, depois.ultimaAlteracao());
        assertEquals(Chamado.Status.RESOLVIDO, depois.chamado().status());
    }

    @Test
    void autorVazioDepoisDeTrimNaoDeixaChamadoSemPrimeiroEvento() {
        assertThrows(IllegalArgumentException.class, () -> central.abrir("Fictício", Chamado.Prioridade.MEDIA,
                "Descrição", "Categoria", "\u0000\u0007"));
        assertTrue(central.listar().isEmpty());
        var valido = abrir("Fictício", Chamado.Prioridade.MEDIA);
        assertEquals(1, valido.chamado().id());
        assertEquals(1, valido.quantidadeEventos());
    }

    @Test
    void textoVazioDepoisDeNormalizarNaoCorrompeAberturaOuAuditoria() {
        var invalido = "\u0000 \u0007";
        for (var operacao : List.<Runnable>of(
                () -> central.abrir(invalido, Chamado.Prioridade.ALTA, "Descrição", "Categoria", "Autor"),
                () -> central.abrir("Chamado", Chamado.Prioridade.ALTA, invalido, "Categoria", "Autor"),
                () -> central.abrir("Chamado", Chamado.Prioridade.ALTA, "Descrição", invalido, "Autor"),
                () -> central.abrir("Chamado", Chamado.Prioridade.ALTA, "Descrição", "Categoria", invalido))) {
            assertThrows(IllegalArgumentException.class, operacao::run);
            assertTrue(central.listar().isEmpty());
        }
        var detalhe = abrir("Chamado fictício", Chamado.Prioridade.ALTA);
        assertEquals(1, detalhe.chamado().id());
        assertEquals(1, detalhe.quantidadeEventos());
        assertThrows(IllegalArgumentException.class, () -> central.atribuir(1, invalido, "Autor"));
        assertThrows(IllegalArgumentException.class, () -> central.anotar(1, "Autor", invalido));
        assertThrows(IllegalArgumentException.class, () -> central.alterarCategoria(1, invalido, "Autor"));
        assertThrows(IllegalArgumentException.class, () -> central.pesquisar(CentralAtendimento.Filtro.todos().comBusca(invalido), 0, 10));
        assertThrows(IllegalArgumentException.class, () -> central.exportarCsv(CentralAtendimento.Filtro.todos().comBusca(invalido), 0, 10));
        assertEquals(detalhe, central.consultar(1));
        assertEquals(1, central.auditoria(1).size());
    }

    @Test
    void proximosVencimentosAceitamJanelaAlemDaUltimaData() {
        abrir("Chamado histórico", Chamado.Prioridade.ALTA);
        assertTrue(central.proximosVencimentos(LocalDate.MAX.minusDays(1), 2).isEmpty());
    }

    @Test
    void aberturaCalculaPrazoERegistraAuditoria() {
        var detalhe = abrir("VPN indisponível", Chamado.Prioridade.ALTA);
        assertEquals(1, detalhe.chamado().id());
        assertEquals(Chamado.Status.ABERTO, detalhe.chamado().status());
        assertEquals(LocalDate.of(2026, 11, 9), detalhe.chamado().prazo());
        assertEquals(SEXTA, detalhe.abertura());
        assertEquals(1, detalhe.quantidadeEventos());
        assertEquals(RegistroEvento.Tipo.ABERTURA, detalhe.historico().get(0).tipo());
        assertEquals(INSTANTE, detalhe.ultimaAlteracao());
    }

    @Test
    void idsSaoSequenciais() {
        assertEquals(1, abrir("Um", Chamado.Prioridade.BAIXA).chamado().id());
        assertEquals(2, abrir("Dois", Chamado.Prioridade.MEDIA).chamado().id());
        assertEquals(3, abrir("Três", Chamado.Prioridade.ALTA).chamado().id());
    }

    @Test
    void atribuirEResolverPreservamCicloOriginal() {
        var id = abrir("Conta bloqueada", Chamado.Prioridade.MEDIA).chamado().id();
        assertThrows(IllegalStateException.class, () -> central.resolver(id, "Gestor"));
        var atribuido = central.atribuir(id, "Ana", "Gestor");
        assertEquals("Ana", atribuido.chamado().responsavel());
        assertEquals(Chamado.Status.EM_ATENDIMENTO, atribuido.chamado().status());
        var resolvido = central.resolver(id, "Ana");
        assertEquals(Chamado.Status.RESOLVIDO, resolvido.chamado().status());
        assertEquals(3, resolvido.quantidadeEventos());
        assertThrows(IllegalStateException.class, () -> central.atribuir(id, "Bia", "Gestor"));
    }

    @Test
    void resolverNovamenteNaoDuplicaEvento() {
        var id = abrir("Erro", Chamado.Prioridade.ALTA).chamado().id();
        central.atribuir(id, "Ana", "Gestor");
        central.resolver(id, "Ana");
        central.resolver(id, "Ana");
        assertEquals(3, central.auditoria(id).size());
    }

    @Test
    void anotacoesSaoAuditadas() {
        var id = abrir("Acesso", Chamado.Prioridade.BAIXA).chamado().id();
        central.anotar(id, "Ana", "Contato realizado");
        central.anotar(id, "Bia", "Aguardando retorno");
        var eventos = central.auditoria(id);
        assertEquals(3, eventos.size());
        assertEquals("Contato realizado", eventos.get(1).descricao());
        assertEquals("Bia", eventos.get(2).autor());
    }

    @Test
    void etiquetasSaoNormalizadasEIdempotentes() {
        var id = abrir("Acesso", Chamado.Prioridade.BAIXA).chamado().id();
        central.adicionarEtiqueta(id, " URGENTE ", "Ana");
        central.adicionarEtiqueta(id, "urgente", "Ana");
        assertEquals(Set.of("urgente"), central.consultar(id).etiquetas());
        assertEquals(2, central.auditoria(id).size());
        central.removerEtiqueta(id, "Urgente", "Ana");
        central.removerEtiqueta(id, "urgente", "Ana");
        assertTrue(central.consultar(id).etiquetas().isEmpty());
        assertEquals(3, central.auditoria(id).size());
    }

    @Test
    void rejeitaEtiquetaInvalida() {
        var id = abrir("Acesso", Chamado.Prioridade.MEDIA).chamado().id();
        assertThrows(IllegalArgumentException.class,
                () -> central.adicionarEtiqueta(id, "com espaço", "Ana"));
        assertThrows(IllegalArgumentException.class,
                () -> central.adicionarEtiqueta(id, "áé", "Ana"));
        assertThrows(IllegalArgumentException.class,
                () -> central.adicionarEtiqueta(id, "", "Ana"));
    }

    @Test
    void alteracaoDeCategoriaEhAuditadaSomenteQuandoMuda() {
        var id = abrir("Acesso", Chamado.Prioridade.MEDIA).chamado().id();
        central.alterarCategoria(id, "Rede", "Ana");
        central.alterarCategoria(id, "Rede", "Ana");
        assertEquals("Rede", central.consultar(id).categoria());
        assertEquals(2, central.auditoria(id).size());
    }

    @Test
    void snapshotsNaoPodemSerAlteradosExternamente() {
        var id = abrir("Acesso", Chamado.Prioridade.MEDIA).chamado().id();
        var antes = central.consultar(id);
        assertThrows(UnsupportedOperationException.class, () -> antes.etiquetas().add("x"));
        assertThrows(UnsupportedOperationException.class, () -> antes.historico().clear());
        assertThrows(UnsupportedOperationException.class, () -> central.listar().clear());
        central.adicionarEtiqueta(id, "rede", "Ana");
        assertTrue(antes.etiquetas().isEmpty());
        assertEquals(Set.of("rede"), central.consultar(id).etiquetas());
    }

    @Test
    void buscaPorTituloEDescricaoIgnoraMaiusculas() {
        abrir("VPN Indisponível", Chamado.Prioridade.ALTA);
        central.abrir("Outro", Chamado.Prioridade.BAIXA, "Falha de autenticação",
                "Acesso", "Ana");
        assertEquals(1, central.pesquisar(
                CentralAtendimento.Filtro.todos().comBusca("vpn"), 0, 10).total());
        assertEquals(1, central.pesquisar(
                CentralAtendimento.Filtro.todos().comBusca("AUTENTICAÇÃO"), 0, 10).total());
    }

    @Test
    void filtroInvalidoFalhaMesmoSemCandidatos() {
        var filtro = CentralAtendimento.Filtro.todos().comStatus(Chamado.Status.RESOLVIDO);
        var vencimentoSemData = new CentralAtendimento.Filtro(Chamado.Status.RESOLVIDO,
                null, null, null, null, null, true, null);
        for (var invalido : List.of(filtro.comEtiqueta("com espaço"),
                filtro.comCategoria(" "), filtro.comResponsavel(" "), filtro.comBusca(" "), vencimentoSemData)) {
            assertThrows(IllegalArgumentException.class, () -> central.pesquisar(invalido, 0, 10));
        }
        abrir("Chamado fictício", Chamado.Prioridade.ALTA);
        assertThrows(IllegalArgumentException.class, () -> central.pesquisar(filtro.comEtiqueta("com espaço"), 0, 10));
        assertThrows(IllegalArgumentException.class, () -> central.pesquisar(vencimentoSemData, 0, 10));
    }

    @Test
    void filtraStatusPrioridadeCategoriaEResponsavel() {
        var id = abrir("Falha", Chamado.Prioridade.CRITICA).chamado().id();
        abrir("Solicitação", Chamado.Prioridade.BAIXA);
        central.atribuir(id, "Ana", "Gestor");
        var filtro = CentralAtendimento.Filtro.todos()
                .comStatus(Chamado.Status.EM_ATENDIMENTO)
                .comPrioridade(Chamado.Prioridade.CRITICA)
                .comCategoria("acesso")
                .comResponsavel("ANA");
        assertEquals(1, central.pesquisar(filtro, 0, 20).total());
        assertEquals(0, central.pesquisar(filtro.comStatus(Chamado.Status.RESOLVIDO), 0, 20).total());
    }

    @Test
    void filtraEtiquetasEVencimentos() {
        var id = abrir("Falha", Chamado.Prioridade.CRITICA).chamado().id();
        abrir("Solicitação", Chamado.Prioridade.BAIXA);
        central.adicionarEtiqueta(id, "incidente", "Ana");
        assertEquals(1, central.pesquisar(
                CentralAtendimento.Filtro.todos().comEtiqueta("Incidente"), 0, 20).total());
        assertEquals(1, central.pesquisar(
                CentralAtendimento.Filtro.todos().comVencidos(LocalDate.of(2026, 11, 7)),
                0, 20).total());
    }

    @Test
    void naoContaChamadoResolvidoComoVencido() {
        var id = abrir("Falha", Chamado.Prioridade.CRITICA).chamado().id();
        central.atribuir(id, "Ana", "Gestor");
        central.resolver(id, "Ana");
        assertEquals(0, central.pesquisar(
                CentralAtendimento.Filtro.todos().comVencidos(LocalDate.of(2026, 11, 9)),
                0, 20).total());
    }

    @Test
    void ordenaFilaPorPrioridadeEData() {
        abrir("Baixa", Chamado.Prioridade.BAIXA);
        abrir("Alta", Chamado.Prioridade.ALTA);
        abrir("Crítica", Chamado.Prioridade.CRITICA);
        var itens = central.pesquisar(CentralAtendimento.Filtro.todos(), 0, 10).itens();
        assertEquals(List.of("Crítica", "Alta", "Baixa"),
                itens.stream().map(d -> d.chamado().titulo()).toList());
    }

    @Test
    void paginacaoRespeitaLimitesETotal() {
        for (int i = 0; i < 7; i++) abrir("Chamado " + i, Chamado.Prioridade.MEDIA);
        var primeira = central.pesquisar(CentralAtendimento.Filtro.todos(), 0, 3);
        assertEquals(7, primeira.total());
        assertEquals(3, primeira.itens().size());
        assertEquals(3, primeira.totalPaginas());
        assertTrue(primeira.temProxima());
        assertEquals(1, central.pesquisar(CentralAtendimento.Filtro.todos(), 2, 3).itens().size());
        assertTrue(central.pesquisar(CentralAtendimento.Filtro.todos(), 4, 3).itens().isEmpty());
    }

    @Test
    void paginaMuitoDistanteNaoIndicaProximaPagina() {
        abrir("Chamado registrado", Chamado.Prioridade.MEDIA);
        var pagina = central.pesquisar(CentralAtendimento.Filtro.todos(), Integer.MAX_VALUE, 200);

        assertTrue(pagina.itens().isEmpty());
        assertEquals(1, pagina.totalPaginas());
        assertFalse(pagina.temProxima());
    }

    @Test
    void totalDePaginasArredondaSemEstourarOLimiteLong() {
        var pagina = new CentralAtendimento.Pagina(List.of(), 0, 200, Long.MAX_VALUE);
        assertEquals(Long.MAX_VALUE / 200 + 1, pagina.totalPaginas());
        assertTrue(pagina.temProxima());
    }

    @Test
    void rejeitaPaginacaoInvalida() {
        assertThrows(IllegalArgumentException.class,
                () -> central.pesquisar(CentralAtendimento.Filtro.todos(), -1, 10));
        assertThrows(IllegalArgumentException.class,
                () -> central.pesquisar(CentralAtendimento.Filtro.todos(), 0, 0));
        assertThrows(IllegalArgumentException.class,
                () -> central.pesquisar(CentralAtendimento.Filtro.todos(), 0, 201));
    }

    @Test
    void filaDeTriagemPriorizaAtrasoSemAlterarChamados() {
        var sla = PoliticaSla.padrao()
                .comPrazo(Chamado.Prioridade.BAIXA, 0)
                .comPrazo(Chamado.Prioridade.ALTA, 0)
                .comPrazo(Chamado.Prioridade.MEDIA, 1)
                .comPrazo(Chamado.Prioridade.CRITICA, 3);
        central = new CentralAtendimento(Clock.fixed(INSTANTE, ZoneOffset.UTC), sla);
        abrir("Crítico", Chamado.Prioridade.CRITICA);
        abrir("Baixo", Chamado.Prioridade.BAIXA);
        abrir("Alto", Chamado.Prioridade.ALTA);
        abrir("Outro baixo", Chamado.Prioridade.BAIXA);
        abrir("Médio", Chamado.Prioridade.MEDIA);
        int encerrado = abrir("Encerrado", Chamado.Prioridade.ALTA).chamado().id();
        central.atribuir(encerrado, "Ana", "Gestor");
        central.resolver(encerrado, "Ana");
        central.atribuir(3, "Ana", "Gestor");

        var segunda = LocalDate.of(2026, 11, 9);
        var fila = central.filaAtendimento(segunda);
        assertEquals(List.of(3, 2, 4, 1, 5), fila.stream().map(d -> d.chamado().id()).toList());
        assertEquals(Chamado.Status.EM_ATENDIMENTO, fila.get(0).chamado().status());
        assertThrows(UnsupportedOperationException.class, fila::clear);
        central.resolver(3, "Ana");
        assertEquals(5, fila.size());
        assertEquals(Chamado.Status.EM_ATENDIMENTO, fila.get(0).chamado().status());
        assertEquals(List.of(2, 4, 1, 5),
                central.filaAtendimento(segunda).stream().map(d -> d.chamado().id()).toList());
    }

    @Test
    void proximosVencimentosNaoIncluemPassadosNemResolvidos() {
        abrir("Crítica", Chamado.Prioridade.CRITICA);
        abrir("Alta", Chamado.Prioridade.ALTA);
        var id = abrir("Média", Chamado.Prioridade.MEDIA).chamado().id();
        central.atribuir(id, "Ana", "Gestor");
        central.resolver(id, "Ana");
        assertEquals(List.of("Alta"),
                central.proximosVencimentos(LocalDate.of(2026, 11, 9), 2).stream()
                        .map(d -> d.chamado().titulo()).toList());
    }

    @Test
    void metricasConsolidamStatusPrazosEGrupos() {
        var id = abrir("Crítica", Chamado.Prioridade.CRITICA).chamado().id();
        abrir("Baixa", Chamado.Prioridade.BAIXA);
        central.atribuir(id, "Ana", "Gestor");
        var metricas = central.metricas(LocalDate.of(2026, 11, 7));
        assertEquals(2, metricas.total());
        assertEquals(1, metricas.abertos());
        assertEquals(1, metricas.emAtendimento());
        assertEquals(0, metricas.resolvidos());
        assertEquals(1, metricas.vencidos());
        assertEquals(2, metricas.pendentes());
        assertEquals(1, metricas.porResponsavel().get("Ana"));
        assertEquals(2, metricas.porCategoria().get("Acesso"));
        assertEquals(1, metricas.porPrioridade().get(Chamado.Prioridade.CRITICA));
    }

    @Test
    void percentualResolvidosEhSeguroComZeroChamados() {
        assertEquals(0.0, central.metricas(SEXTA).percentualResolvidos());
        var id = abrir("Falha", Chamado.Prioridade.ALTA).chamado().id();
        central.atribuir(id, "Ana", "Gestor");
        central.resolver(id, "Ana");
        assertEquals(100.0, central.metricas(SEXTA).percentualResolvidos());
    }

    @Test
    void auditoriaGlobalRespeitaIntervalo() {
        abrir("A", Chamado.Prioridade.BAIXA);
        abrir("B", Chamado.Prioridade.ALTA);
        assertEquals(2, central.auditoriaGlobal(INSTANTE, INSTANTE).size());
        assertTrue(central.auditoriaGlobal(INSTANTE.plusSeconds(1),
                INSTANTE.plusSeconds(10)).isEmpty());
        assertThrows(IllegalArgumentException.class, () ->
                central.auditoriaGlobal(INSTANTE.plusSeconds(1), INSTANTE));
    }

    @Test
    void exportaSomentePaginaFiltradaSemAlterarChamados() {
        abrir("Não incluir", Chamado.Prioridade.BAIXA);
        abrir("=Teste 1", Chamado.Prioridade.ALTA);
        abrir("Teste 2", Chamado.Prioridade.ALTA);
        var antes = central.listar();
        var filtro = CentralAtendimento.Filtro.todos().comPrioridade(Chamado.Prioridade.ALTA);
        var primeira = CsvChamados.lerRelatorio(central.exportarCsv(filtro, 0, 1));
        var segunda = CsvChamados.lerRelatorio(central.exportarCsv(filtro, 1, 1));
        assertEquals(2, primeira.size());
        assertEquals("2", primeira.get(1).get(0));
        assertEquals("'=Teste 1", primeira.get(1).get(1));
        assertEquals(2, segunda.size());
        assertEquals("3", segunda.get(1).get(0));
        assertEquals(List.of(CsvChamados.CABECALHO),
                CsvChamados.lerRelatorio(central.exportarCsv(filtro, 2, 1)));
        assertThrows(IllegalArgumentException.class, () -> central.exportarCsv(filtro.comBusca(" "), 0, 10));
        assertThrows(IllegalArgumentException.class, () -> central.exportarCsv(filtro, 0, 201));
        assertEquals(antes, central.listar());
    }

    @Test
    void exportaCsvComCamposReaisEProtecaoDeFormula() {
        abrir("=HYPERLINK(1)", Chamado.Prioridade.ALTA);
        var linhas = CsvChamados.lerRelatorio(central.exportarCsv());
        assertEquals(2, linhas.size());
        assertEquals("'=HYPERLINK(1)", linhas.get(1).get(1));
        assertEquals("ALTA", linhas.get(1).get(2));
        assertEquals("Acesso", linhas.get(1).get(7));
    }

    @Test
    void rejeitaChamadoDesconhecido() {
        assertThrows(IllegalArgumentException.class, () -> central.consultar(99));
        assertThrows(IllegalArgumentException.class, () -> central.atribuir(99, "Ana", "Gestor"));
        assertThrows(IllegalArgumentException.class, () -> central.anotar(99, "Ana", "nota"));
        assertThrows(IllegalArgumentException.class, () -> central.resolver(99, "Ana"));
    }

    @Test
    void rejeitaCamposInvalidosSemCriarChamados() {
        assertThrows(IllegalArgumentException.class, () ->
                central.abrir("A", Chamado.Prioridade.ALTA, " ", "Rede", "Ana"));
        assertThrows(IllegalArgumentException.class, () ->
                central.abrir("A", Chamado.Prioridade.ALTA, "desc", " ", "Ana"));
        assertThrows(IllegalArgumentException.class, () ->
                central.abrir("A", Chamado.Prioridade.ALTA, "desc", "Rede", ""));
        assertEquals(0, central.listar().size());
    }

    @Test
    void rejeitaServicoPreenchidoParaEvitarMetadadosOrfaos() {
        var service = new HelpdeskService();
        service.abrir("Pré-existente", Chamado.Prioridade.ALTA, SEXTA);
        assertThrows(IllegalArgumentException.class, () ->
                new CentralAtendimento(service, Clock.systemUTC(), PoliticaSla.padrao()));
    }

    @Test
    void servicoVinculadoNaoPermiteMudancasPorForaDaCentral() {
        var service = new HelpdeskService();
        central = new CentralAtendimento(service, Clock.fixed(INSTANTE, ZoneOffset.UTC),
                PoliticaSla.padrao());
        var id = abrir("Chamado auditado", Chamado.Prioridade.ALTA).chamado().id();
        assertThrows(IllegalStateException.class,
                () -> service.abrir("Sem auditoria", Chamado.Prioridade.ALTA, SEXTA));
        assertThrows(IllegalStateException.class, () -> service.atribuir(id, "Outro"));
        assertEquals(Chamado.Status.ABERTO, central.consultar(id).chamado().status());
        assertEquals(1, central.auditoria(id).size());
        central.atribuir(id, "Ana", "Gestor");
        assertThrows(IllegalStateException.class, () -> service.resolver(id));
        assertEquals(Chamado.Status.EM_ATENDIMENTO, service.listar().get(0).status());
        central.resolver(id, "Ana");
        assertEquals(3, central.auditoria(id).size());
        assertEquals(1, central.listar().size());
    }

    @Test
    void servicoVazioNaoPodePertencerADuasCentrais() {
        var service = new HelpdeskService();
        central = new CentralAtendimento(service, Clock.fixed(INSTANTE, ZoneOffset.UTC),
                PoliticaSla.padrao());
        assertThrows(IllegalStateException.class,
                () -> new CentralAtendimento(service, Clock.systemUTC(), PoliticaSla.padrao()));
        assertEquals(1, abrir("Primeiro", Chamado.Prioridade.MEDIA).chamado().id());
    }
    @Test
    void resumoDeFluxoUsaEventosEIntervaloInclusivoSemMutacao() {
        var relogio = new RelogioFalhavel();
        central = new CentralAtendimento(relogio, PoliticaSla.padrao());
        var id = abrir("TITULO_PRIVADO", Chamado.Prioridade.ALTA).chamado().id();
        relogio.agora = INSTANTE.plusSeconds(1);
        central.atribuir(id, "PESSOA_PRIVADA", "AUTOR_PRIVADO");
        relogio.agora = INSTANTE.plusSeconds(2);
        central.resolver(id, "AUTOR_PRIVADO");
        central.resolver(id, "AUTOR_PRIVADO");
        abrir("OUTRO_TITULO", Chamado.Prioridade.BAIXA);
        relogio.agora = INSTANTE.plusSeconds(3);
        central.anotar(id, "AUTOR_PRIVADO", "NOTA_PRIVADA");
        var antes = central.listar();
        assertEquals(new CentralAtendimento.Fluxo(2, 1),
                central.resumoFluxo(INSTANTE, INSTANTE.plusSeconds(2)));
        assertEquals(new CentralAtendimento.Fluxo(1, 1),
                central.resumoFluxo(INSTANTE.plusSeconds(2), INSTANTE.plusSeconds(2)));
        assertEquals(new CentralAtendimento.Fluxo(0, 0),
                central.resumoFluxo(INSTANTE.plusSeconds(3), INSTANTE.plusSeconds(3)));
        var texto = RelatorioHelpdesk.markdownFluxo(central, INSTANTE, INSTANTE.plusSeconds(2));
        assertTrue(texto.contains("| Aberturas | 2 |"));
        assertTrue(texto.contains("| Resoluções | 1 |"));
        assertFalse(texto.contains("PRIVADO"));
        assertFalse(texto.contains("OUTRO_TITULO"));
        assertEquals(antes, central.listar());
    }

    @Test
    void resumoFluxoValidaIntervaloEConsultasVazias() {
        assertEquals(new CentralAtendimento.Fluxo(0, 0), central.resumoFluxo(INSTANTE, INSTANTE));
        assertThrows(IllegalArgumentException.class,
                () -> central.resumoFluxo(INSTANTE, INSTANTE.minusNanos(1)));
        assertThrows(NullPointerException.class, () -> central.resumoFluxo(null, INSTANTE));
        assertThrows(NullPointerException.class, () -> central.resumoFluxo(INSTANTE, null));
    }
    @Test
    void resumoHistoricoReconstruiEstadosPorInstanteSemAlterarDados() {
        var relogio = new RelogioFalhavel();
        central = new CentralAtendimento(relogio, PoliticaSla.padrao());
        var id = abrir("TITULO_PRIVADO", Chamado.Prioridade.ALTA).chamado().id();
        relogio.agora = INSTANTE.plusSeconds(1);
        central.atribuir(id, "PESSOA_PRIVADA", "AUTOR_PRIVADO");
        relogio.agora = INSTANTE.plusSeconds(2);
        central.resolver(id, "AUTOR_PRIVADO");
        central.resolver(id, "AUTOR_PRIVADO");
        abrir("OUTRO_TITULO", Chamado.Prioridade.BAIXA);
        relogio.agora = INSTANTE.plusSeconds(3);
        central.anotar(id, "AUTOR_PRIVADO", "NOTA_PRIVADA");
        var antes = central.listar();
        assertEquals(new CentralAtendimento.Situacao(0, 0, 0),
                central.resumoSituacaoEm(INSTANTE.minusNanos(1)));
        assertEquals(new CentralAtendimento.Situacao(1, 0, 0),
                central.resumoSituacaoEm(INSTANTE));
        assertEquals(new CentralAtendimento.Situacao(0, 1, 0),
                central.resumoSituacaoEm(INSTANTE.plusSeconds(1)));
        assertEquals(new CentralAtendimento.Situacao(1, 0, 1),
                central.resumoSituacaoEm(INSTANTE.plusSeconds(2)));
        assertEquals(new CentralAtendimento.Situacao(1, 0, 1),
                central.resumoSituacaoEm(INSTANTE.plusSeconds(3)));
        var texto = RelatorioHelpdesk.markdownSituacaoEm(central, INSTANTE.plusSeconds(1));
        assertTrue(texto.contains("| Em atendimento | 1 |"));
        assertFalse(texto.contains("PRIVADO"));
        assertFalse(texto.contains("OUTRO_TITULO"));
        assertEquals(antes, central.listar());
    }

    @Test
    void resumoHistoricoRespeitaOrdemDeEventosNoMesmoInstanteEVazio() {
        assertEquals(new CentralAtendimento.Situacao(0, 0, 0),
                central.resumoSituacaoEm(INSTANTE));
        var id = abrir("Chamado fictício", Chamado.Prioridade.MEDIA).chamado().id();
        central.atribuir(id, "Pessoa fictícia", "Operador");
        central.resolver(id, "Operador");
        assertEquals(new CentralAtendimento.Situacao(0, 0, 1),
                central.resumoSituacaoEm(INSTANTE));
        assertThrows(NullPointerException.class, () -> central.resumoSituacaoEm(null));
    }
}
