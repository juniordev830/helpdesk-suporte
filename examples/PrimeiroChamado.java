import br.junior.helpdesk.CentralAtendimento;
import br.junior.helpdesk.Chamado;
import br.junior.helpdesk.PoliticaSla;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

public class PrimeiroChamado {
    public static void main(String[] args) {
        var relogio = Clock.fixed(Instant.parse("2026-01-05T12:00:00Z"), ZoneOffset.UTC);
        var hoje = LocalDate.now(relogio);
        var central = new CentralAtendimento(relogio, PoliticaSla.padrao());
        var aberto = central.abrir("VPN fictícia", Chamado.Prioridade.ALTA,
                "Exemplo local de suporte", "Rede", "Solicitante exemplo");
        int id = aberto.chamado().id();
        central.atribuir(id, "Ana Exemplo", "Coordenação");
        System.out.println("Prazo: " + central.consultar(id).chamado().prazo());
        System.out.println("Pendentes antes de resolver: " + central.filaAtendimento(hoje).size());
        System.out.println("Alta, próximos dois dias: " + central.resumoPrazos(hoje, 2)
                .get(Chamado.Prioridade.ALTA).proximos());
        central.resolver(id, "Ana Exemplo");
        System.out.println("Pendentes após resolver: " + central.filaAtendimento(hoje).size());
        System.out.println("Eventos de auditoria: " + central.auditoria(id).size());
        var fluxo = central.resumoFluxo(relogio.instant(), relogio.instant());
        System.out.println("Fluxo: " + fluxo.aberturas() + " abertura, " + fluxo.resolucoes() + " resolução");
        var situacao = central.resumoSituacaoEm(relogio.instant());
        System.out.println("Situação registrada: " + situacao.resolvidos() + " resolvido");
    }
}
