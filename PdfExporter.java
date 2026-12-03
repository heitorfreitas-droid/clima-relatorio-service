package br.edu.ucsal.clima.relatorios;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.stereotype.Component;

/** PDF A4 com cabeçalho (título, responsável, emissão, total) e um bloco por registro. */
@Component
public class PdfExporter {

    private static final float MARGEM = 40;
    private static final float LARGURA_UTIL = PDRectangle.A4.getWidth() - 2 * MARGEM;
    private static final float TOPO = PDRectangle.A4.getHeight() - MARGEM;
    private static final float RODAPE = 50;

    private record Linha(String texto, boolean negrito, float tamanho, float espacoAntes) { }

    public byte[] gerar(Relatorio r) {
        try (PDDocument documento = new PDDocument(); ByteArrayOutputStream saida = new ByteArrayOutputStream()) {
            PDType1Font normal = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            PDType1Font negrito = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);

            List<Linha> linhas = new ArrayList<>();
            linhas.add(new Linha(r.titulo(), true, 15, 0));
            linhas.add(new Linha("Sistema CLIMA - relatório \"" + r.tipo() + "\"", false, 9, 6));
            linhas.add(new Linha("Responsável: " + r.responsavel(), false, 9, 2));
            linhas.add(new Linha("Emissão: " + Valores.texto(r.emitidoEm()), false, 9, 2));
            linhas.add(new Linha("Total de registros: " + r.totalRegistros(), false, 9, 2));
            if (r.linhas().isEmpty()) {
                linhas.add(new Linha("Nenhum registro encontrado.", false, 10, 14));
            }
            int n = 1;
            for (Map<String, Object> registro : r.linhas()) {
                linhas.add(new Linha("Registro " + n++, true, 10, 12));
                for (String coluna : r.colunas()) {
                    String texto = coluna + ": " + Valores.texto(registro.get(coluna));
                    boolean primeira = true;
                    for (String parte : quebrar(seguro(texto), normal, 9, LARGURA_UTIL)) {
                        linhas.add(new Linha(primeira ? parte : "    " + parte, false, 9, 1));
                        primeira = false;
                    }
                }
            }

            PDPageContentStream conteudo = null;
            float y = 0;
            int pagina = 0;
            for (Linha linha : linhas) {
                float altura = linha.tamanho() + 3 + linha.espacoAntes();
                if (conteudo == null || y - altura < RODAPE) {
                    if (conteudo != null) conteudo.close();
                    PDPage nova = new PDPage(PDRectangle.A4);
                    documento.addPage(nova);
                    conteudo = new PDPageContentStream(documento, nova);
                    pagina++;
                    escrever(conteudo, normal, 8, MARGEM, 25, seguro("Sistema CLIMA - " + r.titulo() + " - página " + pagina));
                    y = TOPO;
                }
                y -= altura;
                escrever(conteudo, linha.negrito() ? negrito : normal, linha.tamanho(), MARGEM, y, seguro(linha.texto()));
            }
            if (conteudo != null) conteudo.close();
            documento.save(saida);
            return saida.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Falha ao gerar o PDF do relatório", e);
        }
    }

    private static void escrever(PDPageContentStream c, PDType1Font fonte, float tamanho, float x, float y, String texto)
            throws IOException {
        c.beginText();
        c.setFont(fonte, tamanho);
        c.newLineAtOffset(x, y);
        c.showText(texto);
        c.endText();
    }

    /** Quebra o texto em linhas que cabem na largura, por palavras; palavras longas são cortadas. */
    static List<String> quebrar(String texto, PDType1Font fonte, float tamanho, float largura) throws IOException {
        List<String> linhas = new ArrayList<>();
        StringBuilder atual = new StringBuilder();
        for (String palavra : texto.split(" ", -1)) {
            String tentativa = atual.isEmpty() ? palavra : atual + " " + palavra;
            if (medir(tentativa, fonte, tamanho) <= largura) {
                atual = new StringBuilder(tentativa);
                continue;
            }
            if (!atual.isEmpty()) {
                linhas.add(atual.toString());
                atual = new StringBuilder();
            }
            String resto = palavra;
            while (medir(resto, fonte, tamanho) > largura) {
                int corte = resto.length() - 1;
                while (corte > 1 && medir(resto.substring(0, corte), fonte, tamanho) > largura) corte--;
                linhas.add(resto.substring(0, corte));
                resto = resto.substring(corte);
            }
            atual.append(resto);
        }
        if (!atual.isEmpty() || linhas.isEmpty()) linhas.add(atual.toString());
        return linhas;
    }

    private static float medir(String texto, PDType1Font fonte, float tamanho) throws IOException {
        return fonte.getStringWidth(texto) / 1000 * tamanho;
    }

    /** As fontes padrão do PDF usam WinAnsi: mantém acentos do português e troca o resto por "?". */
    static String seguro(String texto) {
        StringBuilder sb = new StringBuilder(texto.length());
        for (char ch : texto.toCharArray()) {
            if (ch == '\t' || ch == '\n' || ch == '\r') sb.append(' ');
            else if ((ch >= 0x20 && ch <= 0x7E) || (ch >= 0xA0 && ch <= 0xFF)) sb.append(ch);
            else sb.append('?');
        }
        return sb.toString();
    }
}
