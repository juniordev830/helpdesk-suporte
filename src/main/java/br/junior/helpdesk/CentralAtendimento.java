package br.junior.helpdesk;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Application service built on top of the original ticket lifecycle.
 * All mutations are serialized; callers receive immutable snapshots.
 */
public final class CentralAtendimento {
    private final HelpdeskService service;
    private final Object chaveEscrita = new Object();
    private final PoliticaSla sla;
    private final Clock relogio;
    private final Map<Integer, Metadados> metadados = new LinkedHashMap<>();

    private static final class Metadados {
        private String descricao;
        private String categoria;
        private final LocalDate abertura;
        private final Set<String> etiquetas = new HashSet<>();
        private final List<RegistroEvento> historico = new ArrayList<>();

        private Metadados(String descricao, String categoria, LocalDate abertura) {
            this.descricao = descricao;
            this.categoria = categoria;
            this.abertura = abertura;
        }
    }

    public record Detalhe(
            Chamado chamado,
            String descricao,
            String categoria,
            LocalDate abertura,
            Set<String> etiquetas,
            List<RegistroEvento> historico) {
        public Detalhe {
            Objects.requireNonNull(chamado);
            Objects.requireNonNull(descricao);
            Objects.requireNonNull(categoria);
            Objects.requireNonNull(abertura);
            etiquetas = Set.copyOf(etiquetas);
            historico = List.copyOf(historico);
        }

        public boolean vencidoEm(LocalDate data) {
            return chamado.vencido(data);
        }

        public boolean contemEtiqueta(String etiqueta) {
            return etiquetas.contains(normalizarEtiqueta(etiqueta));
        }

        public int quantidadeEventos() {
            return historico.size();
        }

        public Instant ultimaAlteracao() {
            return historico.get(historico.size() - 1).instante();
        }
    }

    public record Filtro(
            Chamado.Status status,
            Chamado.Prioridade prioridade,
            String responsavel,
            String categoria,
            String etiqueta,
            String busca,
            Boolean vencido,
            LocalDate hoje) {
        public static Filtro todos() {
            return new Filtro(null, null, null, null, null, null, null, null);
        }

        public Filtro comStatus(Chamado.Status valor) {
            return new Filtro(valor, prioridade, responsavel, categoria, etiqueta, busca, vencido, hoje);
        }

        public Filtro comPrioridade(Chamado.Prioridade valor) {
            return new Filtro(status, valor, responsavel, categoria, etiqueta, busca, vencido, hoje);
        }

        public Filtro comResponsavel(String valor) {
            return new Filtro(status, prioridade, valor, categoria, etiqueta, busca, vencido, hoje);
        }

        public Filtro comCategoria(String valor) {
            return new Filtro(status, prioridade, responsavel, valor, etiqueta, busca, vencido, hoje);
        }

        public Filtro comEtiqueta(String valor) {
            return new Filtro(status, prioridade, responsavel, categoria, valor, busca, vencido, hoje);
        }

        public Filtro comBusca(String valor) {
            return new Filtro(status, prioridade, responsavel, categoria, etiqueta, valor, vencido, hoje);
        }

        public Filtro comVencidos(LocalDate data) {
            return new Filtro(status, prioridade, responsavel, categoria, etiqueta, busca, true, data);
        }
    }

    public record Pagina(List<Detalhe> itens, int pagina, int tamanho, long total) {
        public Pagina {
            itens = List.copyOf(itens);
            if (pagina < 0 || tamanho < 1 || total < 0) {
                throw new IllegalArgumentException("Paginação inválida");
            }
        }

        public long totalPaginas() {
            return total == 0 ? 0 : 1 + (total - 1) / tamanho;
        }

        public boolean temProxima() {
            return (long) pagina + 1 < totalPaginas();
        }
    }

    public record Metricas(
            int total,
            int abertos,
            int emAtendimento,
            int resolvidos,
            int vencidos,
            Map<Chamado.Prioridade, Long> porPrioridade,
            Map<String, Long> porCategoria,
            Map<String, Long> porResponsavel) {
        public Metricas {
            porPrioridade = Map.copyOf(porPrioridade);
            porCategoria = Map.copyOf(porCategoria);
            porResponsavel = Map.copyOf(porResponsavel);
        }

        public double percentualResolvidos() {
            return total == 0 ? 0.0 : (100.0 * resolvidos) / total;
        }

        public int pendentes() {
            return abertos + emAtendimento;
        }
    }

    public CentralAtendimento(Clock relogio, PoliticaSla sla) {
        this(new HelpdeskService(), relogio, sla);
    }

    /**
     * Vincula exclusivamente a escrita do serviço vazio. Referências externas
     * ainda podem consultar a lista original, mas não modificar chamados.
     */
    public CentralAtendimento(HelpdeskService service, Clock relogio, PoliticaSla sla) {
        this.service = Objects.requireNonNull(service, "Serviço obrigatório");
        this.relogio = Objects.requireNonNull(relogio, "Relógio obrigatório");
        this.sla = Objects.requireNonNull(sla, "Política de SLA obrigatória");
        service.vincular(chaveEscrita);
    }

    public synchronized Detalhe abrir(
            String titulo,
            Chamado.Prioridade prioridade,
            String descricao,
            String categoria,
            String autor) {
        var textoDescricao = texto(descricao, "Descrição", 2000);
        var textoCategoria = texto(categoria, "Categoria", 80);
        var textoAutor = texto(autor, "Autor", 100);
        var instante = Instant.now(relogio);
        var data = LocalDate.ofInstant(instante, relogio.getZone());
        var prazo = sla.prazo(data, prioridade);
        var chamado = service.abrir(chaveEscrita, titulo, prioridade, prazo);
        var meta = new Metadados(textoDescricao, textoCategoria, data);
        metadados.put(chamado.id(), meta);
        meta.historico.add(new RegistroEvento(chamado.id(), RegistroEvento.Tipo.ABERTURA,
                textoAutor, "Chamado aberto", instante));
        return detalhe(chamado);
    }

    public synchronized Detalhe atribuir(int id, String responsavel, String autor) {
        var pessoa = texto(responsavel, "Responsável", 100);
        var quem = texto(autor, "Autor", 100);
        var evento = prepararEvento(id, RegistroEvento.Tipo.ATRIBUICAO, quem, "Atribuído a " + pessoa);
        var chamado = service.atribuir(chaveEscrita, id, pessoa);
        registrar(evento);
        return detalhe(chamado);
    }

    public synchronized Detalhe resolver(int id, String autor) {
        var quem = texto(autor, "Autor", 100);
        var antes = localizar(id);
        if (antes.status() == Chamado.Status.RESOLVIDO) return detalhe(antes);
        var evento = prepararEvento(id, RegistroEvento.Tipo.RESOLUCAO, quem, "Chamado resolvido");
        var depois = service.resolver(chaveEscrita, id);
        registrar(evento);
        return detalhe(depois);
    }

    public synchronized Detalhe anotar(int id, String autor, String nota) {
        var quem = texto(autor, "Autor", 100);
        var mensagem = texto(nota, "Nota", 1000);
        var chamado = localizar(id);
        registrar(prepararEvento(id, RegistroEvento.Tipo.NOTA, quem, mensagem));
        return detalhe(chamado);
    }

    public synchronized Detalhe adicionarEtiqueta(int id, String etiqueta, String autor) {
        var quem = texto(autor, "Autor", 100);
        var tag = normalizarEtiqueta(etiqueta);
        var chamado = localizar(id);
        var meta = metadados.get(id);
        if (!meta.etiquetas.contains(tag)) {
            var evento = prepararEvento(id, RegistroEvento.Tipo.ETIQUETA_ADICIONADA, quem, tag);
            meta.etiquetas.add(tag);
            registrar(evento);
        }
        return detalhe(chamado);
    }

    public synchronized Detalhe removerEtiqueta(int id, String etiqueta, String autor) {
        var quem = texto(autor, "Autor", 100);
        var tag = normalizarEtiqueta(etiqueta);
        var chamado = localizar(id);
        var meta = metadados.get(id);
        if (meta.etiquetas.contains(tag)) {
            var evento = prepararEvento(id, RegistroEvento.Tipo.ETIQUETA_REMOVIDA, quem, tag);
            meta.etiquetas.remove(tag);
            registrar(evento);
        }
        return detalhe(chamado);
    }

    public synchronized Detalhe alterarCategoria(int id, String categoria, String autor) {
        var quem = texto(autor, "Autor", 100);
        var nova = texto(categoria, "Categoria", 80);
        var chamado = localizar(id);
        var meta = metadados.get(id);
        if (!meta.categoria.equals(nova)) {
            var evento = prepararEvento(id, RegistroEvento.Tipo.CATEGORIA_ALTERADA, quem, nova);
            meta.categoria = nova;
            registrar(evento);
        }
        return detalhe(chamado);
    }

    public synchronized Detalhe consultar(int id) {
        return detalhe(localizar(id));
    }

    public synchronized List<Detalhe> listar() {
        return service.listar().stream().map(this::detalhe).toList();
    }

    public synchronized List<RegistroEvento> auditoria(int id) {
        localizar(id);
        return List.copyOf(metadados.get(id).historico);
    }

    public synchronized List<RegistroEvento> auditoriaGlobal(Instant inicio, Instant fim) {
        Objects.requireNonNull(inicio);
        Objects.requireNonNull(fim);
        if (fim.isBefore(inicio)) throw new IllegalArgumentException("Intervalo inválido");
        return metadados.values().stream()
                .flatMap(meta -> meta.historico.stream())
                .filter(evento -> evento.entre(inicio, fim))
                .sorted(Comparator.comparing(RegistroEvento::instante)
                        .thenComparingInt(RegistroEvento::chamadoId))
                .toList();
    }

    /** Contagens de eventos terminais e iniciais no intervalo, não saldo histórico. */
    public record Fluxo(long aberturas, long resolucoes) {}

    /**
     * Conta aberturas e resoluções pelos instantes efetivos dos eventos, inclusive
     * nas duas extremidades. Não expõe autores, títulos, IDs ou notas.
     */
    public synchronized Fluxo resumoFluxo(Instant inicio, Instant fim) {
        Objects.requireNonNull(inicio, "Início obrigatório");
        Objects.requireNonNull(fim, "Fim obrigatório");
        if (fim.isBefore(inicio)) throw new IllegalArgumentException("Intervalo inválido");
        long aberturas = 0;
        long resolucoes = 0;
        for (var meta : metadados.values()) {
            for (var evento : meta.historico) {
                if (evento.instante().isBefore(inicio) || evento.instante().isAfter(fim)) continue;
                if (evento.tipo() == RegistroEvento.Tipo.ABERTURA) aberturas++;
                else if (evento.tipo() == RegistroEvento.Tipo.RESOLUCAO) resolucoes++;
            }
        }
        return new Fluxo(aberturas, resolucoes);
    }

    /** Contagens de estados do ciclo de vida, sem identificação de chamados. */
    public record Situacao(long abertos, long emAtendimento, long resolvidos) {}

    /**
     * Reconstrói o estado registrado de cada chamado até o instante inclusivo.
     * Eventos de um chamado são cronológicos; empates seguem a ordem de registro.
     * Chamados ainda não abertos não contam. Não prevê eventos futuros.
     */
    public synchronized Situacao resumoSituacaoEm(Instant referencia) {
        Objects.requireNonNull(referencia, "Referência obrigatória");
        long abertos = 0;
        long emAtendimento = 0;
        long resolvidos = 0;
        for (var meta : metadados.values()) {
            Chamado.Status estado = null;
            for (var evento : meta.historico) {
                if (evento.instante().isAfter(referencia)) break;
                switch (evento.tipo()) {
                    case ABERTURA -> estado = Chamado.Status.ABERTO;
                    case ATRIBUICAO -> estado = Chamado.Status.EM_ATENDIMENTO;
                    case RESOLUCAO -> estado = Chamado.Status.RESOLVIDO;
                    default -> { /* Anotações não alteram o estado. */ }
                }
            }
            if (estado == null) continue;
            switch (estado) {
                case ABERTO -> abertos++;
                case EM_ATENDIMENTO -> emAtendimento++;
                case RESOLVIDO -> resolvidos++;
            }
        }
        return new Situacao(abertos, emAtendimento, resolvidos);
    }

    public synchronized Pagina pesquisar(Filtro filtro, int pagina, int tamanho) {
        validarFiltro(filtro);
        if (pagina < 0 || tamanho < 1 || tamanho > 200) {
            throw new IllegalArgumentException("Página ou tamanho inválido");
        }
        var encontrados = listar().stream()
                .filter(d -> corresponde(d, filtro))
                .sorted(Comparator
                        .comparingInt((Detalhe d) -> d.chamado().prioridade().ordinal()).reversed()
                        .thenComparing(d -> d.chamado().prazo())
                        .thenComparingInt(d -> d.chamado().id()))
                .toList();
        long inicio = (long) pagina * tamanho;
        if (inicio >= encontrados.size()) return new Pagina(List.of(), pagina, tamanho, encontrados.size());
        int fim = (int) Math.min(inicio + tamanho, encontrados.size());
        return new Pagina(encontrados.subList((int) inicio, fim), pagina, tamanho, encontrados.size());
    }

    /** Retorna uma fila de triagem somente para consulta. */
    public synchronized List<Detalhe> filaAtendimento(LocalDate hoje) {
        Objects.requireNonNull(hoje, "Data obrigatória");
        return service.listar().stream()
                .filter(c -> c.status() != Chamado.Status.RESOLVIDO)
                .sorted(Comparator.comparing((Chamado c) -> !c.vencido(hoje))
                        .thenComparing(Comparator.comparing(Chamado::prioridade).reversed())
                        .thenComparing(Chamado::prazo)
                        .thenComparingInt(Chamado::id))
                .map(this::detalhe)
                .toList();
    }

    public synchronized List<Detalhe> proximosVencimentos(LocalDate hoje, int dias) {
        Objects.requireNonNull(hoje);
        if (dias < 0 || dias > 365) throw new IllegalArgumentException("Janela inválida");
        return listar().stream()
                .filter(d -> d.chamado().status() != Chamado.Status.RESOLVIDO)
                .filter(d -> !d.chamado().prazo().isBefore(hoje))
                .filter(d -> ChronoUnit.DAYS.between(hoje, d.chamado().prazo()) <= dias)
                .sorted(Comparator.comparing(d -> d.chamado().prazo()))
                .toList();
    }

    /** Contagens mutuamente exclusivas de chamados ainda pendentes. */
    public record Prazos(int vencidos, int hoje, int proximos, int posteriores) {}

    /** Retrato atual por prioridade, sem dados individuais ou alteração de estado. */
    public synchronized Map<Chamado.Prioridade, Prazos> resumoPrazos(LocalDate hoje, int dias) {
        Objects.requireNonNull(hoje, "Data obrigatória");
        if (dias < 0 || dias > 365) throw new IllegalArgumentException("Janela inválida");
        var contagens = new EnumMap<Chamado.Prioridade, int[]>(Chamado.Prioridade.class);
        for (var prioridade : Chamado.Prioridade.values()) {
            contagens.put(prioridade, new int[4]);
        }
        for (var chamado : service.listar()) {
            if (chamado.status() == Chamado.Status.RESOLVIDO) continue;
            long restante = ChronoUnit.DAYS.between(hoje, chamado.prazo());
            int faixa = restante < 0 ? 0 : restante == 0 ? 1 : restante <= dias ? 2 : 3;
            contagens.get(chamado.prioridade())[faixa]++;
        }
        var resumo = new EnumMap<Chamado.Prioridade, Prazos>(Chamado.Prioridade.class);
        contagens.forEach((prioridade, c) ->
                resumo.put(prioridade, new Prazos(c[0], c[1], c[2], c[3])));
        return Map.copyOf(resumo);
    }

    public synchronized Metricas metricas(LocalDate hoje) {
        Objects.requireNonNull(hoje);
        var todos = listar();
        int abertos = (int) todos.stream().filter(d -> d.chamado().status() == Chamado.Status.ABERTO).count();
        int atendendo = (int) todos.stream().filter(d -> d.chamado().status() == Chamado.Status.EM_ATENDIMENTO).count();
        int resolvidos = (int) todos.stream().filter(d -> d.chamado().status() == Chamado.Status.RESOLVIDO).count();
        int vencidos = (int) todos.stream().filter(d -> d.vencidoEm(hoje)).count();
        var prioridades = new EnumMap<Chamado.Prioridade, Long>(Chamado.Prioridade.class);
        for (var prioridade : Chamado.Prioridade.values()) prioridades.put(prioridade, 0L);
        todos.forEach(d -> prioridades.merge(d.chamado().prioridade(), 1L, Long::sum));
        var categorias = todos.stream().collect(Collectors.groupingBy(
                Detalhe::categoria, Collectors.counting()));
        var responsaveis = todos.stream().filter(d -> d.chamado().responsavel() != null)
                .collect(Collectors.groupingBy(d -> d.chamado().responsavel(), Collectors.counting()));
        return new Metricas(todos.size(), abertos, atendendo, resolvidos, vencidos,
                prioridades, categorias, responsaveis);
    }

    public synchronized String exportarCsv() {
        return CsvChamados.exportar(listar());
    }

    /** Exporta somente a página selecionada, com os mesmos filtros e ordem da pesquisa. */
    public synchronized String exportarCsv(Filtro filtro, int pagina, int tamanho) {
        return CsvChamados.exportar(pesquisar(filtro, pagina, tamanho).itens());
    }

    public PoliticaSla politicaSla() {
        return sla;
    }

    private static void validarFiltro(Filtro filtro) {
        Objects.requireNonNull(filtro, "Filtro obrigatório");
        if (filtro.vencido() != null && filtro.hoje() == null) {
            throw new IllegalArgumentException("Data do filtro obrigatória");
        }
        if (filtro.etiqueta() != null) normalizarEtiqueta(filtro.etiqueta());
        if (filtro.responsavel() != null) texto(filtro.responsavel(), "Responsável", 100);
        if (filtro.categoria() != null) texto(filtro.categoria(), "Categoria", 80);
        if (filtro.busca() != null && filtro.busca().trim().isBlank()) {
            throw new IllegalArgumentException("Busca inválida");
        }
    }

    private boolean corresponde(Detalhe d, Filtro f) {
        var c = d.chamado();
        if (f.status() != null && c.status() != f.status()) return false;
        if (f.prioridade() != null && c.prioridade() != f.prioridade()) return false;
        if (f.responsavel() != null && !igual(c.responsavel(), f.responsavel())) return false;
        if (f.categoria() != null && !igual(d.categoria(), f.categoria())) return false;
        if (f.etiqueta() != null && !d.contemEtiqueta(f.etiqueta())) return false;
        if (f.vencido() != null) {
            if (d.vencidoEm(f.hoje()) != f.vencido()) return false;
        }
        if (f.busca() != null) {
            var busca = f.busca().trim().toLowerCase(Locale.ROOT);
            if (!c.titulo().toLowerCase(Locale.ROOT).contains(busca)
                    && !d.descricao().toLowerCase(Locale.ROOT).contains(busca)) return false;
        }
        return true;
    }

    private static boolean igual(String primeiro, String segundo) {
        return primeiro != null && primeiro.equalsIgnoreCase(segundo.trim());
    }

    private Chamado localizar(int id) {
        return service.listar().stream().filter(c -> c.id() == id).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Chamado não encontrado: " + id));
    }

    private Detalhe detalhe(Chamado chamado) {
        var meta = metadados.get(chamado.id());
        if (meta == null) throw new IllegalStateException("Metadados ausentes");
        return new Detalhe(chamado, meta.descricao, meta.categoria, meta.abertura,
                meta.etiquetas, meta.historico);
    }

    // Prepare fallible clock access and event validation before changing state.
    private RegistroEvento prepararEvento(int id, RegistroEvento.Tipo tipo, String autor, String descricao) {
        var meta = metadados.get(id);
        if (meta == null) throw new IllegalArgumentException("Chamado não encontrado: " + id);
        var instante = Instant.now(relogio);
        var anterior = meta.historico.get(meta.historico.size() - 1).instante();
        if (instante.isBefore(anterior)) {
            throw new IllegalStateException("Relógio anterior ao último evento do chamado");
        }
        return new RegistroEvento(id, tipo, autor, descricao, instante);
    }

    private void registrar(RegistroEvento evento) {
        metadados.get(evento.chamadoId()).historico.add(evento);
    }

    static String texto(String valor, String campo, int limite) {
        var normalizado = valor == null ? null : valor.trim();
        if (normalizado == null || normalizado.isBlank() || normalizado.length() > limite) {
            throw new IllegalArgumentException(campo + " inválido");
        }
        return normalizado;
    }

    static String normalizarEtiqueta(String etiqueta) {
        var valor = texto(etiqueta, "Etiqueta", 40).toLowerCase(Locale.ROOT);
        if (!valor.matches("[a-z0-9][a-z0-9_-]*")) {
            throw new IllegalArgumentException("Etiqueta deve conter letras, números, _ ou -");
        }
        return valor;
    }
}
