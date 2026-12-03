package br.edu.ucsal.clima.relatorios;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/** Relatório já filtrado conforme o perfil do usuário, pronto para virar JSON, CSV ou PDF. */
public record Relatorio(
    String tipo,
    String titulo,
    String responsavel,
    OffsetDateTime emitidoEm,
    List<String> colunas,
    List<Map<String, Object>> linhas) {

    public int totalRegistros() {
        return linhas.size();
    }
}
