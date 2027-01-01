package br.junior.helpdesk;

import java.time.LocalDate;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;

/** Human-readable operational report with bounded, escaped output. */
public final class RelatorioHelpdesk {
    private RelatorioHelpdesk() {}

    public static String markdown(CentralAtendimento central, LocalDate hoje) {
        Objects.requireNonNull(central);
        Objects.requireNonNull(hoje);
        synchronized (central) {
            return markdownDetalhado(central, hoje);
        }
    }

    private static String markdownDetalhado(CentralAtendimento central, LocalDate hoje) {
        var metricas = central.metricas(hoje);
        var texto = new StringBuilder("# Relatório de atendimento\n\n");
        indicadores(texto, metricas, hoje, null);
        texto.append("\n## Categorias\n\n");
        if (metricas.porCategoria().isEmpty()) texto.append("Nenhuma categoria cadastrada.\n");
        else grupos(texto, metricas.porCategoria());
        texto.append("\n## Responsáveis\n\n");
        if (metricas.porResponsavel().isEmpty()) texto.append("Nenhum responsável atribuído.\n");
        else grupos(texto, metricas.porResponsavel());
        texto.append("\n## Próximos vencimentos (2 dias corridos)\n\n");
        var proximos = central.proximosVencimentos(hoje, 2);
        if (proximos.isEmpty()) {
            texto.append("Nenhum chamado com vencimento iminente.\n");
        } else {
            texto.append("| ID | Título | Prazo | Prioridade | Responsável |\n")
                    .append("|---:|---|---|---|---|\n");
            for (var detalhe : proximos.stream().limit(200).toList()) {
                var chamado = detalhe.chamado();
                texto.append("| ").append(chamado.id()).append(" | ")
                        .append(escaparMarkdown(chamado.titulo())).append(" | ")
                        .append(chamado.prazo()).append(" | ")
                        .append(chamado.prioridade()).append(" | ")
                        .append(escaparMarkdown(chamado.responsavel() == null
                                ? "Não atribuído" : chamado.responsavel())).append(" |\n");
            }
            if (proximos.size() > 200) {
                texto.append("\nExibindo os primeiros 200 de ")
                        .append(proximos.size()).append(" chamados próximos do vencimento.\n");
            }
        }
        texto.append("\n## Chamados vencidos\n\n");
        var vencidos = central.pesquisar(
                CentralAtendimento.Filtro.todos().comVencidos(hoje), 0, 200).itens();
        if (vencidos.isEmpty()) {
            texto.append("Nenhum chamado vencido.\n");
        } else {
            texto.append("| ID | Título | Prazo | Prioridade |\n|---:|---|---|---|\n");
            for (var detalhe : vencidos) {
                var chamado = detalhe.chamado();
                texto.append("| ").append(chamado.id()).append(" | ")
                        .append(escaparMarkdown(chamado.titulo())).append(" | ")
                        .append(chamado.prazo()).append(" | ")
                        .append(chamado.prioridade()).append(" |\n");
            }
            if (metricas.vencidos() > vencidos.size()) {
                texto.append("\nExibindo os primeiros ").append(vencidos.size())
                        .append(" de ").append(metricas.vencidos()).append(" chamados vencidos.\n");
            }
        }
        return texto.toString();
    }

    /** Somente contagens fixas; não inclui campos livres ou registros individuais. */
    public static String markdownResumo(CentralAtendimento central, LocalDate hoje) {
        Objects.requireNonNull(central);
        Objects.requireNonNull(hoje);
        synchronized (central) {
            var texto = new StringBuilder("# Resumo de atendimento\n\n");
            indicadores(texto, central.metricas(hoje), hoje,
                    central.proximosVencimentos(hoje, 2).size());
            return texto.toString();
        }
    }

    /** Planejamento de prazos sem expor títulos, pessoas ou registros individuais. */
    public static String markdownPrazos(CentralAtendimento central, LocalDate hoje, int dias) {
        Objects.requireNonNull(central);
        var resumo = central.resumoPrazos(hoje, dias);
        var texto = new StringBuilder("# Planejamento de prazos\n\n")
                .append("Data de referência: ").append(hoje)
                .append(" · próximos ").append(dias).append(" dias corridos\n\n")
                .append("| Prioridade | Vencidos | Hoje | Próximos | Posteriores |\n")
                .append("|---|---:|---:|---:|---:|\n");
        for (var prioridade : Chamado.Prioridade.values()) {
            var prazos = resumo.get(prioridade);
            texto.append("| ").append(prioridade).append(" | ").append(prazos.vencidos())
                    .append(" | ").append(prazos.hoje()).append(" | ").append(prazos.proximos())
                    .append(" | ").append(prazos.posteriores()).append(" |\n");
        }
        return texto.toString();
    }

    /** Relatório agregado de entradas e resoluções pelos eventos do intervalo. */
    public static String markdownFluxo(CentralAtendimento central, Instant inicio, Instant fim) {
        Objects.requireNonNull(central);
        var fluxo = central.resumoFluxo(inicio, fim);
        return "# Fluxo de chamados\n\n"
                + "Intervalo inclusivo: " + inicio + " a " + fim + "\n\n"
                + "| Evento | Quantidade |\n|---|---:|\n"
                + "| Aberturas | " + fluxo.aberturas() + " |\n"
                + "| Resoluções | " + fluxo.resolucoes() + " |\n";
    }

    /** Resumo de estados registrados até a referência, sem campos individuais. */
    public static String markdownSituacaoEm(CentralAtendimento central, Instant referencia) {
        Objects.requireNonNull(central);
        var situacao = central.resumoSituacaoEm(referencia);
        return "# Situação histórica de chamados\n\n"
                + "Referência inclusiva: " + referencia + "\n\n"
                + "| Estado | Quantidade |\n|---|---:|\n"
                + "| Abertos | " + situacao.abertos() + " |\n"
                + "| Em atendimento | " + situacao.emAtendimento() + " |\n"
                + "| Resolvidos | " + situacao.resolvidos() + " |\n";
    }

    private static void indicadores(StringBuilder texto, CentralAtendimento.Metricas metricas,
                                    LocalDate hoje, Integer proximos) {
        texto.append("Data de referência: ").append(hoje).append("\n\n");
        texto.append("## Indicadores\n\n");
        texto.append("| Indicador | Quantidade |\n|---|---:|\n");
        linha(texto, "Total", metricas.total());
        linha(texto, "Abertos", metricas.abertos());
        linha(texto, "Em atendimento", metricas.emAtendimento());
        linha(texto, "Resolvidos", metricas.resolvidos());
        linha(texto, "Vencidos", metricas.vencidos());
        if (proximos != null) linha(texto, "Próximos vencimentos (2 dias corridos)", proximos);
        texto.append("\n## Prioridades\n\n");
        for (var prioridade : Chamado.Prioridade.values()) {
            texto.append("- ").append(prioridade).append(": ")
                    .append(metricas.porPrioridade().getOrDefault(prioridade, 0L)).append("\n");
        }
    }

    private static void linha(StringBuilder sb, String titulo, int valor) {
        sb.append("| ").append(titulo).append(" | ").append(valor).append(" |\n");
    }

    private static void grupos(StringBuilder sb, Map<String, Long> grupos) {
        grupos.entrySet().stream().sorted(Map.Entry.comparingByKey())
                .forEach(e -> sb.append("- ").append(escaparMarkdown(e.getKey()))
                        .append(": ").append(e.getValue()).append("\n"));
    }

    // Keep ordinary Unicode, including RTL text and emoji joiners. Only
    // explicit visual direction controls, terminal controls and separators
    // are made visible; the underlying ticket remains unchanged.
    private static String visivelEmLinha(String valor) {
        var resultado = new StringBuilder();
        valor.codePoints().forEach(ponto -> {
            if (ponto == '\r' || ponto == '\n') {
                resultado.append(' ');
            } else if (Character.isISOControl(ponto) || ponto == 0x2028 || ponto == 0x2029
                    || ponto == 0x061c || ponto == 0x200e || ponto == 0x200f
                    || (ponto >= 0x202a && ponto <= 0x202e)
                    || (ponto >= 0x2066 && ponto <= 0x2069)) {
                resultado.append(String.format(java.util.Locale.ROOT, "U+%04X", ponto));
            } else {
                resultado.appendCodePoint(ponto);
            }
        });
        return resultado.toString();
    }

    static String escaparMarkdown(String valor) {
        Objects.requireNonNull(valor);
        return visivelEmLinha(valor).replace("\\", "\\\\")
                .replace("&", "&amp;")
                .replace("|", "\\|")
                .replace("[", "\\[")
                .replace("]", "\\]")
                .replace("(", "\\(")
                .replace(")", "\\)")
                .replace("!", "\\!")
                .replace("*", "\\*")
                .replace("_", "\\_")
                .replace("`", "\\`")
                .replace("~", "\\~")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
    }
}
