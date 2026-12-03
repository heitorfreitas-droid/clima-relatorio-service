package br.edu.ucsal.clima.relatorios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

class ExportadoresTest {

    private static final OffsetDateTime EMISSAO = OffsetDateTime.of(2026, 12, 2, 10, 30, 0, 0, ZoneOffset.ofHours(-3));

    @Test
    void csvTemCabecalhoColunasNaOrdemEAcentos() {
        Map<String, Object> linha = new LinkedHashMap<>();
        linha.put("sigla", "EST-01");
        linha.put("nome", "Estação São João");
        linha.put("latitude", -12.97);
        Relatorio r = new Relatorio("estacoes", "Cadastro de estações", "admin@clima.local", EMISSAO,
            List.of("sigla", "nome", "latitude"), List.of(linha));

        String csv = new String(new CsvExporter().gerar(r), StandardCharsets.UTF_8);

        assertTrue(csv.startsWith("﻿"), "BOM para o Excel reconhecer UTF-8");
        assertTrue(csv.contains("Total de registros;1"));
        assertTrue(csv.contains("\"sigla\";\"nome\";\"latitude\""));
        assertTrue(csv.contains("\"EST-01\";\"Estação São João\";\"-12.97\""), "número negativo não é tratado como fórmula");
    }

    @Test
    void csvNeutralizaFormulasEAspas() {
        assertEquals("\"'=HYPERLINK(\"\"http://x\"\")\"", CsvExporter.celula("=HYPERLINK(\"http://x\")"));
        assertEquals("\"'+cmd\"", CsvExporter.celula("+cmd"));
        assertEquals("\"'@SUM(A1)\"", CsvExporter.celula("@SUM(A1)"));
        assertEquals("\"'-2+3\"", CsvExporter.celula("-2+3"));
        assertEquals("\"-12.5\"", CsvExporter.celula("-12.5"));
        assertEquals("\"\"", CsvExporter.celula(null));
        assertEquals("\"TEMPERATURA, UMIDADE\"", CsvExporter.celula(List.of("TEMPERATURA", "UMIDADE")));
    }

    @Test
    void csvSemRegistrosInformaQueEstaVazio() {
        Relatorio r = new Relatorio("reservas", "Reservas", "ana@clima.local", EMISSAO, List.of("id"), List.of());
        String csv = new String(new CsvExporter().gerar(r), StandardCharsets.UTF_8);
        assertTrue(csv.contains("Nenhum registro encontrado"));
    }

    @Test
    void pdfValidoComVariasPaginasETextoLegivel() throws Exception {
        List<Map<String, Object>> linhas = new ArrayList<>();
        for (int i = 1; i <= 120; i++) {
            Map<String, Object> l = new LinkedHashMap<>();
            l.put("sigla", "EST-" + i);
            l.put("nome", "Estação de Medição Nº " + i + " – Litoral");   // travessão fora do WinAnsi vira "?"
            l.put("descricao", "x".repeat(400));                          // palavra longa precisa ser quebrada
            linhas.add(l);
        }
        Relatorio r = new Relatorio("estacoes", "Cadastro de estações meteorológicas", "admin@clima.local", EMISSAO,
            List.of("sigla", "nome", "descricao"), linhas);

        byte[] bytes = new PdfExporter().gerar(r);

        assertEquals("%PDF", new String(bytes, 0, 4, StandardCharsets.US_ASCII));
        try (PDDocument doc = Loader.loadPDF(bytes)) {
            assertTrue(doc.getNumberOfPages() > 1);
            String texto = new PDFTextStripper().getText(doc);
            assertTrue(texto.contains("Cadastro de estações meteorológicas"));
            assertTrue(texto.contains("Total de registros: 120"));
            assertTrue(texto.contains("EST-120"));
        }
    }

    @Test
    void pdfVazioAindaGeraDocumento() throws Exception {
        Relatorio r = new Relatorio("auditoria", "Registros de auditoria", "admin@clima.local", EMISSAO, List.of(), List.of());
        try (PDDocument doc = Loader.loadPDF(new PdfExporter().gerar(r))) {
            assertEquals(1, doc.getNumberOfPages());
            assertTrue(new PDFTextStripper().getText(doc).contains("Nenhum registro encontrado"));
        }
    }
}
