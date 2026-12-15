package br.junior.helpdesk.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest(classes = HelpdeskDemoApplication.class)
class IndicadoresDemoControllerTest {
    private static final String ENDPOINT = "/api/demo/indicadores";
    @Autowired WebApplicationContext context;
    private MockMvc mvc;

    @BeforeEach
    void iniciarMvc() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void publicaSomenteIndicadoresDaAmostra() throws Exception {
        mvc.perform(get(ENDPOINT))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.dataReferencia").value("2026-01-06"))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.abertos").value(1))
                .andExpect(jsonPath("$.emAtendimento").value(1))
                .andExpect(jsonPath("$.resolvidos").value(1))
                .andExpect(jsonPath("$.vencidos").value(1))
                .andExpect(jsonPath("$.porPrioridade.CRITICA").value(1))
                .andExpect(jsonPath("$.porPrioridade.BAIXA").value(0))
                .andExpect(jsonPath("$.porResponsavel").doesNotExist())
                .andExpect(jsonPath("$.chamados").doesNotExist());
    }

    @Test
    void recalculaVencimentoParaADataSolicitada() throws Exception {
        mvc.perform(get(ENDPOINT).param("data", "2026-01-07"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dataReferencia").value("2026-01-07"))
                .andExpect(jsonPath("$.vencidos").value(2));
        mvc.perform(get(ENDPOINT).param("data", "2026-02-10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vencidos").value(2));
    }

    @Test
    void rejeitaDataVaziaOuInvalida() throws Exception {
        for (String valor : new String[] {"", "2026-02-30", "07/01/2026"}) {
            mvc.perform(get(ENDPOINT).param("data", valor)).andExpect(status().isBadRequest());
        }
    }

    @Test
    void triagemRetornaSomenteCamposDaDemonstracaoEmOrdem() throws Exception {
        mvc.perform(get("/api/demo/triagem"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"dataReferencia":"2026-01-06","chamados":[
                          {"id":1,"status":"ABERTO","prioridade":"CRITICA","prazo":"2026-01-05","vencido":true},
                          {"id":2,"status":"EM_ATENDIMENTO","prioridade":"ALTA","prazo":"2026-01-06","vencido":false}
                        ]}
                        """, org.springframework.test.json.JsonCompareMode.STRICT));
    }

    @Test
    void triagemFiltraPrioridadeSemAlterarAmostra() throws Exception {
        var endpoint = "/api/demo/triagem";
        mvc.perform(get(endpoint).param("prioridade", "ALTA").param("vencido", "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chamados.length()").value(1))
                .andExpect(jsonPath("$.chamados[0].id").value(2));
        mvc.perform(get(endpoint).param("prioridade", "BAIXA"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chamados.length()").value(0));
        mvc.perform(get(endpoint).param("prioridade", "INVALIDA"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(endpoint)).andExpect(status().isOk())
                .andExpect(jsonPath("$.chamados.length()").value(2));
    }

    @Test
    void triagemPaginaDepoisDosFiltrosSemMudarAResposta() throws Exception {
        var endpoint = "/api/demo/triagem";
        mvc.perform(get(endpoint).param("limite", "1").param("pagina", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chamados.length()").value(1))
                .andExpect(jsonPath("$.chamados[0].id").value(2));
        mvc.perform(get(endpoint).param("limite", "1").param("vencido", "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chamados[0].id").value(2));
        mvc.perform(get(endpoint).param("limite", "200").param("pagina", "2147483647"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chamados.length()").value(0));
        mvc.perform(get(endpoint).param("pagina", "2")).andExpect(status().isBadRequest());
        mvc.perform(get(endpoint).param("limite", "201")).andExpect(status().isBadRequest());
        mvc.perform(get(endpoint).param("limite", "1").param("pagina", "0")).andExpect(status().isBadRequest());
        mvc.perform(get(endpoint)).andExpect(jsonPath("$.chamados.length()").value(2));
    }

    @Test
    void triagemRespeitaDataEPermaneceSomenteLeitura() throws Exception {
        var endpoint = "/api/demo/triagem";
        mvc.perform(get(endpoint).param("data", "2026-01-07"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dataReferencia").value("2026-01-07"))
                .andExpect(jsonPath("$.chamados[1].vencido").value(true));
        mvc.perform(get(endpoint).param("data", "2026-02-30"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(endpoint)).andExpect(status().isMethodNotAllowed());
    }

    @Test
    void filtraTriagemPorVencimentoSemMudarOrdemOuFormato() throws Exception {
        var endpoint = "/api/demo/triagem";
        mvc.perform(get(endpoint).param("vencido", "true"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"dataReferencia":"2026-01-06","chamados":[
                          {"id":1,"status":"ABERTO","prioridade":"CRITICA","prazo":"2026-01-05","vencido":true}
                        ]}
                        """, org.springframework.test.json.JsonCompareMode.STRICT));
        mvc.perform(get(endpoint).param("vencido", "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chamados.length()").value(1))
                .andExpect(jsonPath("$.chamados[0].id").value(2))
                .andExpect(jsonPath("$.chamados[0].vencido").value(false));
        mvc.perform(get(endpoint).param("vencido", "true").param("data", "2026-01-07"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chamados[0].id").value(1))
                .andExpect(jsonPath("$.chamados[1].id").value(2));
        mvc.perform(get(endpoint).param("vencido", "false").param("data", "2026-01-07"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chamados").isEmpty());
    }

    @Test
    void rejeitaOpcoesDeVencimentoInvalidas() throws Exception {
        for (String valor : new String[] {"", "1", "TRUE", "sim"}) {
            mvc.perform(get("/api/demo/triagem").param("vencido", valor))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void filtraStatusDaTriagemComDataEVencimento() throws Exception {
        var endpoint = "/api/demo/triagem";
        mvc.perform(get(endpoint).param("status", "ABERTO"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"dataReferencia":"2026-01-06","chamados":[
                          {"id":1,"status":"ABERTO","prioridade":"CRITICA","prazo":"2026-01-05","vencido":true}
                        ]}
                        """, org.springframework.test.json.JsonCompareMode.STRICT));
        mvc.perform(get(endpoint).param("status", "EM_ATENDIMENTO").param("vencido", "true")
                        .param("data", "2026-01-07"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chamados.length()").value(1))
                .andExpect(jsonPath("$.chamados[0].id").value(2));
        mvc.perform(get(endpoint).param("status", "EM_ATENDIMENTO").param("vencido", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chamados").isEmpty());
        for (String valor : new String[] {"", "aberto", "RESOLVIDO", "imprevisto"}) {
            mvc.perform(get(endpoint).param("status", valor)).andExpect(status().isBadRequest());
        }
    }

    @Test
    void filtraPrazoExatoNaTriagemSemMudarADataDeReferencia() throws Exception {
        var endpoint = "/api/demo/triagem";
        mvc.perform(get(endpoint).param("prazo", "2026-01-06"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"dataReferencia":"2026-01-06","chamados":[
                          {"id":2,"status":"EM_ATENDIMENTO","prioridade":"ALTA","prazo":"2026-01-06","vencido":false}
                        ]}
                        """, org.springframework.test.json.JsonCompareMode.STRICT));
        mvc.perform(get(endpoint).param("prazo", "2026-01-06").param("data", "2026-01-07")
                        .param("status", "EM_ATENDIMENTO").param("vencido", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dataReferencia").value("2026-01-07"))
                .andExpect(jsonPath("$.chamados.length()").value(1))
                .andExpect(jsonPath("$.chamados[0].id").value(2));
        mvc.perform(get(endpoint).param("prazo", "2026-01-08"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chamados").isEmpty());
        for (String valor : new String[] {"", "2026-02-30", "06/01/2026"}) {
            mvc.perform(get(endpoint).param("prazo", valor)).andExpect(status().isBadRequest());
        }
    }

    @Test
    void filtraIntervaloInclusivoSemMudarOrdemOuReferenciaDaTriagem() throws Exception {
        var endpoint = "/api/demo/triagem";
        mvc.perform(get(endpoint).param("prazoDe", "2026-01-05").param("prazoAte", "2026-01-06"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chamados.length()").value(2))
                .andExpect(jsonPath("$.chamados[0].id").value(1))
                .andExpect(jsonPath("$.chamados[1].id").value(2));
        mvc.perform(get(endpoint).param("prazoDe", "2026-01-06").param("prazoAte", "2026-01-06")
                        .param("data", "2026-01-07").param("status", "EM_ATENDIMENTO").param("vencido", "true"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"dataReferencia":"2026-01-07","chamados":[
                          {"id":2,"status":"EM_ATENDIMENTO","prioridade":"ALTA","prazo":"2026-01-06","vencido":true}
                        ]}
                        """, org.springframework.test.json.JsonCompareMode.STRICT));
        mvc.perform(get(endpoint).param("prazoDe", "2026-01-06"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chamados.length()").value(1))
                .andExpect(jsonPath("$.chamados[0].id").value(2));
        mvc.perform(get(endpoint).param("prazoAte", "2026-01-05"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chamados.length()").value(1))
                .andExpect(jsonPath("$.chamados[0].id").value(1));
        mvc.perform(get(endpoint).param("prazoDe", "2026-01-07"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chamados").isEmpty());
    }

    @Test
    void rejeitaIntervalosInvalidosOuCombinadosComPrazoExato() throws Exception {
        var endpoint = "/api/demo/triagem";
        mvc.perform(get(endpoint).param("prazoDe", "2026-01-06").param("prazoAte", "2026-01-05"))
                .andExpect(status().isBadRequest());
        for (String parametro : new String[] {"prazoDe", "prazoAte"}) {
            for (String valor : new String[] {"", "2026-02-30", "06/01/2026"}) {
                mvc.perform(get(endpoint).param(parametro, valor)).andExpect(status().isBadRequest());
            }
            mvc.perform(get(endpoint).param("prazo", "2026-01-06").param(parametro, "2026-01-06"))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void naoAceitaMudancaPorHttp() throws Exception {
        mvc.perform(post(ENDPOINT)).andExpect(status().isMethodNotAllowed());
    }
}
