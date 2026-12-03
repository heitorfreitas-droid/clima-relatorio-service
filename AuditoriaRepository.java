package br.edu.ucsal.clima.relatorios;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Acesso ao schema "relatorios". A tabela só aceita INSERT (UPDATE/DELETE são barrados por trigger). */
@Repository
public class AuditoriaRepository {

    private static final TypeReference<Map<String, Object>> MAPA = new TypeReference<>() { };

    private final NamedParameterJdbcTemplate db;
    private final ObjectMapper json;
    private final RowMapper<Map<String, Object>> linha;

    public AuditoriaRepository(NamedParameterJdbcTemplate db, ObjectMapper json) {
        this.db = db;
        this.json = json;
        this.linha = (rs, n) -> {
            Map<String, Object> e = new LinkedHashMap<>();
            e.put("id", rs.getObject("id", UUID.class));
            e.put("ocorrido_em", rs.getObject("ocorrido_em", OffsetDateTime.class));
            e.put("servico", rs.getString("servico"));
            e.put("acao", rs.getString("acao"));
            e.put("entidade", rs.getString("entidade"));
            e.put("entidade_id", rs.getString("entidade_id"));
            e.put("responsavel", rs.getString("responsavel"));
            e.put("descricao", rs.getString("descricao"));
            e.put("detalhes", lerJson(rs.getString("detalhes")));
            e.put("ip_origem", rs.getString("ip_origem"));
            return e;
        };
    }

    public void registrar(EventoAuditoria e) {
        Map<String, Object> p = new HashMap<>();
        p.put("id", e.id());
        p.put("servico", e.servico());
        p.put("acao", e.acao());
        p.put("entidade", e.entidade());
        p.put("entidadeId", e.entidadeId());
        p.put("responsavel", e.responsavel());
        p.put("descricao", e.descricao());
        p.put("detalhes", escreverJson(e.detalhes()));
        p.put("ip", e.ipOrigem());
        p.put("ocorridoEm", e.ocorridoEm());
        db.update("""
            INSERT INTO relatorios.evento_auditoria
                (id, servico, acao, entidade, entidade_id, responsavel, descricao, detalhes, ip_origem, ocorrido_em)
            VALUES (:id, :servico, :acao, :entidade, :entidadeId, :responsavel, :descricao,
                    CAST(:detalhes AS jsonb), :ip, :ocorridoEm)""", p);
    }

    public List<Map<String, Object>> listar(EventoAuditoria.Filtro f, int pagina, int tamanho) {
        Map<String, Object> p = new HashMap<>();
        String sql = "SELECT * FROM relatorios.evento_auditoria" + where(f, p)
            + " ORDER BY ocorrido_em DESC, id LIMIT :limite OFFSET :deslocamento";
        p.put("limite", tamanho);
        p.put("deslocamento", (long) pagina * tamanho);
        return db.query(sql, p, linha);
    }

    public long contar(EventoAuditoria.Filtro f) {
        Map<String, Object> p = new HashMap<>();
        Long total = db.queryForObject("SELECT count(*) FROM relatorios.evento_auditoria" + where(f, p), p, Long.class);
        return total == null ? 0 : total;
    }

    /** Linha do tempo de uma entidade (ex.: reserva X), da mais antiga para a mais recente. */
    public List<Map<String, Object>> historicoDaEntidade(String entidade, String entidadeId) {
        return db.query("""
            SELECT * FROM relatorios.evento_auditoria
             WHERE entidade = :entidade AND entidade_id = :id
             ORDER BY ocorrido_em, id""", Map.of("entidade", entidade, "id", entidadeId), linha);
    }

    /** Monta o WHERE só com parâmetros nomeados: nenhum valor do usuário entra no texto SQL. */
    private static String where(EventoAuditoria.Filtro f, Map<String, Object> p) {
        StringBuilder w = new StringBuilder(" WHERE 1=1");
        if (f.servico() != null) { w.append(" AND servico = :servico"); p.put("servico", f.servico()); }
        if (f.acao() != null) { w.append(" AND acao = :acao"); p.put("acao", f.acao()); }
        if (f.entidade() != null) { w.append(" AND entidade = :entidade"); p.put("entidade", f.entidade()); }
        if (f.entidadeId() != null) { w.append(" AND entidade_id = :entidadeId"); p.put("entidadeId", f.entidadeId()); }
        if (f.responsavel() != null) { w.append(" AND lower(responsavel) = lower(:responsavel)"); p.put("responsavel", f.responsavel()); }
        if (f.de() != null) { w.append(" AND ocorrido_em >= :de"); p.put("de", f.de()); }
        if (f.ate() != null) { w.append(" AND ocorrido_em < :ate"); p.put("ate", f.ate()); }
        return w.toString();
    }

    private String escreverJson(Map<String, Object> detalhes) {
        try {
            return json.writeValueAsString(detalhes == null ? Map.of() : detalhes);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Detalhes de auditoria não serializáveis", e);
        }
    }

    private Map<String, Object> lerJson(String texto) {
        if (texto == null) return Map.of();
        try {
            return json.readValue(texto, MAPA);
        } catch (JsonProcessingException e) {
            return Map.of("bruto", texto);
        }
    }
}
