package br.junior.helpdesk.api;

import br.junior.helpdesk.CentralAtendimento;
import br.junior.helpdesk.Chamado;
import br.junior.helpdesk.PoliticaSla;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/demo")
public class IndicadoresDemoController {
    private static final LocalDate DATA_PADRAO = LocalDate.of(2026, 1, 6);
    private final CentralAtendimento central = criarAmostra();

    @GetMapping("/indicadores")
    public Indicadores consultar(@RequestParam(name = "data", required = false) String data) {
        var referencia = data == null ? DATA_PADRAO : lerData(data);
        var metricas = central.metricas(referencia);
        return new Indicadores(referencia, metricas.total(), metricas.abertos(), metricas.emAtendimento(),
                metricas.resolvidos(), metricas.vencidos(), metricas.porPrioridade());
    }

    @GetMapping("/triagem")
    public Triagem consultarTriagem(
            @RequestParam(name = "data", required = false) String data,
            @RequestParam(name = "vencido", required = false) String vencido,
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "prazo", required = false) String prazo,
            @RequestParam(name = "prazoDe", required = false) String prazoDe,
            @RequestParam(name = "prazoAte", required = false) String prazoAte,
            @RequestParam(name = "prioridade", required = false) String prioridade,
            @RequestParam(name = "pagina", required = false) String pagina,
            @RequestParam(name = "limite", required = false) String limite) {
        var referencia = data == null ? DATA_PADRAO : lerData(data);
        var filtroVencido = lerVencido(vencido);
        var filtroStatus = lerStatusPendente(status);
        var filtroPrioridade = lerPrioridade(prioridade);
        if (prazo != null && (prazoDe != null || prazoAte != null)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Use prazo ou prazoDe/prazoAte, não ambos.");
        }
        var filtroPrazo = prazo == null ? null : lerData(prazo);
        var limiteInferior = prazoDe == null ? null : lerData(prazoDe);
        var limiteSuperior = prazoAte == null ? null : lerData(prazoAte);
        if (limiteInferior != null && limiteSuperior != null && limiteInferior.isAfter(limiteSuperior)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "prazoDe deve ser anterior ou igual a prazoAte.");
        }
        if (pagina != null && limite == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Informe limite junto com pagina.");
        }
        int numeroPagina = lerInteiroPositivo(pagina, 1, Integer.MAX_VALUE, "pagina");
        int tamanhoPagina = lerInteiroPositivo(limite, Integer.MAX_VALUE, 200, "limite");
        var chamados = central.filaAtendimento(referencia).stream()
                .map(CentralAtendimento.Detalhe::chamado)
                .map(chamado -> new ItemTriagem(chamado.id(), chamado.status(), chamado.prioridade(),
                        chamado.prazo(), chamado.vencido(referencia)))
                .filter(item -> filtroVencido == null || item.vencido() == filtroVencido)
                .filter(item -> filtroStatus == null || item.status() == filtroStatus)
                .filter(item -> filtroPrioridade == null || item.prioridade() == filtroPrioridade)
                .filter(item -> filtroPrazo == null || item.prazo().equals(filtroPrazo))
                .filter(item -> limiteInferior == null || !item.prazo().isBefore(limiteInferior))
                .filter(item -> limiteSuperior == null || !item.prazo().isAfter(limiteSuperior))
                .skip((numeroPagina - 1L) * tamanhoPagina)
                .limit(tamanhoPagina)
                .toList();
        return new Triagem(referencia, chamados);
    }

    private static int lerInteiroPositivo(String valor, int padrao, int maximo, String nome) {
        if (valor == null) return padrao;
        try {
            if (valor.matches("[0-9]{1,10}")) {
                int numero = Integer.parseInt(valor);
                if (numero >= 1 && numero <= maximo) return numero;
            }
        } catch (NumberFormatException ignored) {
            // Valores acima da capacidade de int também são inválidos.
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Use " + nome + " de 1 a " + maximo + ".");
    }

    private static Chamado.Prioridade lerPrioridade(String valor) {
        if (valor == null) return null;
        try {
            return Chamado.Prioridade.valueOf(valor);
        } catch (IllegalArgumentException error) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Use prioridade=BAIXA, MEDIA, ALTA ou CRITICA.");
        }
    }

    private static Boolean lerVencido(String valor) {
        if (valor == null) return null;
        return switch (valor) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Use vencido=true ou vencido=false.");
        };
    }

    private static Chamado.Status lerStatusPendente(String valor) {
        if (valor == null) return null;
        return switch (valor) {
            case "ABERTO" -> Chamado.Status.ABERTO;
            case "EM_ATENDIMENTO" -> Chamado.Status.EM_ATENDIMENTO;
            default -> throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Use status=ABERTO ou status=EM_ATENDIMENTO.");
        };
    }

    private static LocalDate lerData(String valor) {
        if (!valor.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Use uma data no formato AAAA-MM-DD.");
        }
        try {
            return LocalDate.parse(valor);
        } catch (DateTimeParseException error) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Use uma data válida.", error);
        }
    }

    private static CentralAtendimento criarAmostra() {
        var clock = Clock.fixed(Instant.parse("2026-01-05T12:00:00Z"), ZoneOffset.UTC);
        var central = new CentralAtendimento(clock, PoliticaSla.padrao());
        central.abrir("Conexão de teste indisponível", Chamado.Prioridade.CRITICA,
                "Simulação", "Rede", "Demonstração");
        var atendimento = central.abrir("Acesso de teste", Chamado.Prioridade.ALTA,
                "Simulação", "Acesso", "Demonstração");
        central.atribuir(atendimento.chamado().id(), "Operador de teste", "Demonstração");
        var resolvido = central.abrir("Relatório de teste", Chamado.Prioridade.MEDIA,
                "Simulação", "Relatórios", "Demonstração");
        central.atribuir(resolvido.chamado().id(), "Operador de teste", "Demonstração");
        central.resolver(resolvido.chamado().id(), "Demonstração");
        return central;
    }

    public record ItemTriagem(int id, Chamado.Status status, Chamado.Prioridade prioridade,
            LocalDate prazo, boolean vencido) {}

    public record Triagem(LocalDate dataReferencia, List<ItemTriagem> chamados) {}

    public record Indicadores(LocalDate dataReferencia, int total, int abertos, int emAtendimento,
            int resolvidos, int vencidos, Map<Chamado.Prioridade, Long> porPrioridade) {}
}
