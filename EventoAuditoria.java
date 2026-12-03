package br.edu.ucsal.clima.relatorios;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

/** Um registro da trilha de auditoria. */
public record EventoAuditoria(
    UUID id,
    String servico,
    String acao,
    String entidade,
    String entidadeId,
    String responsavel,
    String descricao,
    Map<String, Object> detalhes,
    String ipOrigem,
    OffsetDateTime ocorridoEm) {

    /** Filtros opcionais da consulta de auditoria; campos nulos são ignorados. */
    public record Filtro(String servico, String acao, String entidade, String entidadeId,
                         String responsavel, OffsetDateTime de, OffsetDateTime ate) {
        public static Filtro vazio() {
            return new Filtro(null, null, null, null, null, null, null);
        }
    }
}
