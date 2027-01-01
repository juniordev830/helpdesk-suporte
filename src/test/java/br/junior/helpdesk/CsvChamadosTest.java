package br.junior.helpdesk;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class CsvChamadosTest {
    @Test
    void exportaCabecalhoMesmoSemChamados() {
        var csv = CsvChamados.exportar(List.of());
        assertTrue(csv.startsWith("id,titulo,prioridade"));
        assertEquals(1, CsvChamados.lerRelatorio(csv).size());
    }

    @Test
    void trataAspasVirgulasEQuebrasDeLinha() {
        var dados = List.of("Ana, Maria", "Ele disse \"oi\"", "linha 1\nlinha 2", "");
        var csv = CsvChamados.linha(dados);
        assertEquals(List.of(dados), CsvChamados.ler(csv));
    }

    @Test
    void neutralizaFormulasPerigosas() {
        assertEquals("'=SUM(1)", CsvChamados.escapar("=SUM(1)"));
        assertEquals("'+123", CsvChamados.escapar("+123"));
        assertEquals("'-2", CsvChamados.escapar("-2"));
        assertEquals("'@x", CsvChamados.escapar("@x"));
        assertEquals("'  =x", CsvChamados.escapar("  =x"));
        assertEquals("normal", CsvChamados.escapar("normal"));
    }

    @Test
    void neutralizaPrefixosComBomEEspacosUnicodeSemAlterarTextoOriginal() {
        for (var prefixo : List.of("\uFEFF", " \uFEFF\t", "\u00A0", "\u202F", "\u2007")) {
            for (var operador : List.of("=", "+", "-", "@")) {
                var titulo = prefixo + operador + "ficcao";
                assertEquals(List.of(List.of("'" + titulo)),
                        CsvChamados.ler(CsvChamados.escapar(titulo)));
                assertEquals(List.of(List.of(prefixo + "normal")),
                        CsvChamados.ler(CsvChamados.escapar(prefixo + "normal")));
            }
        }
        var titulo = "\uFEFF\u00A0=ficcao";
        var central = centralComTitulo(titulo);
        assertEquals("'" + titulo, CsvChamados.lerRelatorio(central.exportarCsv()).get(1).get(1));
        assertEquals("'" + titulo, CsvChamados.lerRelatorio(central.exportarCsv(
                CentralAtendimento.Filtro.todos(), 0, 1)).get(1).get(1));
        assertEquals(titulo, central.listar().get(0).chamado().titulo());
    }

    @Test
    void interpretaQuebraDeLinhaWindowsEUnix() {
        var csv = "a,b\r\nc,d\ne,f\r";
        assertEquals(List.of(List.of("a", "b"), List.of("c", "d"), List.of("e", "f")),
                CsvChamados.ler(csv));
    }

    @Test
    void preservaCampoVazioNoFinal() {
        assertEquals(List.of(List.of("a", "")), CsvChamados.ler("a,"));
        assertEquals(List.of(List.of("", "b")), CsvChamados.ler(",b"));
        assertEquals(List.of(List.of("", "")), CsvChamados.ler(","));
    }

    @Test
    void rejeitaAspasMalformadas() {
        assertThrows(IllegalArgumentException.class, () -> CsvChamados.ler("\"ab"));
        assertThrows(IllegalArgumentException.class, () -> CsvChamados.ler("ab\"cd"));
        assertThrows(IllegalArgumentException.class, () -> CsvChamados.ler("\"ab\"cd"));
    }

    @Test
    void rejeitaCabecalhoInvalido() {
        assertThrows(IllegalArgumentException.class, () -> CsvChamados.lerRelatorio("a,b\r\n1,2"));
        assertThrows(IllegalArgumentException.class, () -> CsvChamados.lerRelatorio(""));
        assertThrows(IllegalArgumentException.class, () ->
                CsvChamados.lerRelatorio(String.join(",", CsvChamados.CABECALHO) + "\r\n1,2\r\n"));
    }

    @Test
    void rejeitaCsvMuitoGrande() {
        assertThrows(IllegalArgumentException.class, () -> CsvChamados.ler("x".repeat(2_000_001)));
    }

    @Test
    void rejeitaMaisDeCemColunas() {
        assertThrows(IllegalArgumentException.class, () -> CsvChamados.ler("a,".repeat(101)));
    }

    @Test
    void rejeitaCampoExcessivamenteLongo() {
        assertThrows(IllegalArgumentException.class, () -> CsvChamados.ler("x".repeat(100_001)));
    }

    @Test
    void aplicaLimiteAoConteudoDecodificadoComOuSemAspas() {
        var limite = "x".repeat(100_000);
        assertEquals(List.of(List.of(limite)), CsvChamados.ler(limite));
        assertEquals(List.of(List.of(limite)), CsvChamados.ler("\"" + limite + "\""));
        assertThrows(IllegalArgumentException.class,
                () -> CsvChamados.ler("\"" + limite + "y\""));
    }

    @Test
    void contaAspasEscapadasUmaVezNoLimite() {
        var limite = "\"".repeat(100_000);
        assertEquals(List.of(List.of(limite)), CsvChamados.ler(CsvChamados.escapar(limite)));
        assertThrows(IllegalArgumentException.class,
                () -> CsvChamados.ler(CsvChamados.escapar(limite + "\"")));
    }

    @Test
    void rejeitaCamposNulos() {
        assertThrows(NullPointerException.class, () -> CsvChamados.escapar(null));
        assertThrows(NullPointerException.class, () -> CsvChamados.ler(null));
        assertThrows(NullPointerException.class, () -> CsvChamados.exportar(null));
    }

    private CentralAtendimento centralComTitulo(String titulo) {
        var central = new CentralAtendimento(
                java.time.Clock.fixed(java.time.Instant.parse("2026-11-06T12:00:00Z"),
                        java.time.ZoneOffset.UTC), PoliticaSla.padrao());
        central.abrir(titulo, Chamado.Prioridade.BAIXA, "Descrição fictícia",
                "Categoria fictícia", "Autor fictício");
        return central;
    }

    @Test
    void exportacaoGaranteLimiteDoCampoDecodificadoInclusivePrefixoSeguro() {
        var central = centralComTitulo("=" + "x".repeat(99_998));
        var dados = CsvChamados.lerRelatorio(central.exportarCsv());
        assertEquals(100_000, dados.get(1).get(1).length());
        var grande = centralComTitulo("=" + "x".repeat(99_999));
        var antes = grande.listar();
        assertThrows(IllegalArgumentException.class, grande::exportarCsv);
        assertThrows(IllegalArgumentException.class, () ->
                grande.exportarCsv(CentralAtendimento.Filtro.todos(), 0, 1));
        assertEquals(antes, grande.listar());
    }

    @Test
    void exportacaoGaranteLimiteDeLinhasIncluindoCabecalho() {
        var detalhe = centralComTitulo("Exemplo").listar().get(0);
        assertEquals(10_000, CsvChamados.lerRelatorio(
                CsvChamados.exportar(java.util.Collections.nCopies(9_999, detalhe))).size());
        assertThrows(IllegalArgumentException.class, () ->
                CsvChamados.exportar(java.util.Collections.nCopies(10_000, detalhe)));
    }

    @Test
    void exportacaoGaranteLimiteDoDocumentoIncluindoAspasECrlf() {
        var detalhe = centralComTitulo("a," + "x".repeat(99_990)).listar().get(0);
        var registros = new java.util.ArrayList<>(java.util.Collections.nCopies(19, detalhe));
        var prefixo = CsvChamados.exportar(registros);
        assertEquals(20, CsvChamados.lerRelatorio(prefixo).size());
        var curto = centralComTitulo("x").listar().get(0);
        int fixo = CsvChamados.exportar(List.of(curto)).length()
                - CsvChamados.exportar(List.of()).length() - 1;
        int restante = 2_000_000 - prefixo.length() - fixo;
        assertTrue(restante > 0 && restante < 100_000);
        registros.add(centralComTitulo("x".repeat(restante)).listar().get(0));
        var noLimite = CsvChamados.exportar(registros);
        assertEquals(2_000_000, noLimite.length());
        assertEquals(21, CsvChamados.lerRelatorio(noLimite).size());
        registros.set(19, centralComTitulo("x".repeat(restante + 1)).listar().get(0));
        assertThrows(IllegalArgumentException.class, () -> CsvChamados.exportar(registros));
    }
}
