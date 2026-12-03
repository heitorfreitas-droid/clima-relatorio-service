package br.edu.ucsal.clima.relatorios;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * CSV separado por ";" com BOM UTF-8 (abre com acentos corretos no Excel em português).
 * Células que começam com = + - @ recebem um apóstrofo para não serem executadas como fórmula
 * (CSV injection), exceto números como -12.97.
 */
@Component
public class CsvExporter {

    private static final Pattern NUMERO = Pattern.compile("^-?\\d+([.,]\\d+)?$");

    public byte[] gerar(Relatorio r) {
        StringBuilder sb = new StringBuilder("﻿");
        sb.append("Relatorio;").append(celula(r.titulo())).append('\n');
        sb.append("Responsavel;").append(celula(r.responsavel())).append('\n');
        sb.append("Emissao;").append(celula(r.emitidoEm())).append('\n');
        sb.append("Total de registros;").append(r.totalRegistros()).append('\n');
        sb.append('\n');
        if (r.linhas().isEmpty()) {
            sb.append("Nenhum registro encontrado\n");
        } else {
            sb.append(String.join(";", r.colunas().stream().map(CsvExporter::celula).toList())).append('\n');
            for (Map<String, Object> linha : r.linhas()) {
                for (int i = 0; i < r.colunas().size(); i++) {
                    if (i > 0) sb.append(';');
                    sb.append(celula(linha.get(r.colunas().get(i))));
                }
                sb.append('\n');
            }
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    static String celula(Object bruto) {
        String v = Valores.texto(bruto);
        String inicio = v.stripLeading();
        boolean pareceFormula = !inicio.isEmpty() && "=+-@\t".indexOf(inicio.charAt(0)) >= 0;
        if (pareceFormula && !(bruto instanceof Number) && !NUMERO.matcher(v.trim()).matches()) {
            v = "'" + v;
        }
        return "\"" + v.replace("\"", "\"\"") + "\"";
    }
}
