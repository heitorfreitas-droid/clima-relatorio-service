package br.edu.ucsal.clima.relatorios;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Registro e consulta da trilha de auditoria (logs e histórico das operações relevantes). */
@Service
public class AuditoriaService {

    private static final Pattern IDENTIFICADOR = Pattern.compile("[A-Za-z0-9_.:-]+");
    private static final int TAMANHO_MAXIMO_PAGINA = 200;

    private final AuditoriaRepository repositorio;
    private final Clock relogio;

    public AuditoriaService(AuditoriaRepository repositorio, Clock relogio) {
        this.repositorio = repositorio;
        this.relogio = relogio;
    }

    /**
     * Evento enviado por outro microsserviço. O responsável é sempre o subject do JWT recebido,
     * mesmo que o corpo traga outro valor, para que ninguém registre ações em nome de terceiros.
     */
    public Map<String, Object> registrarEventoExterno(Map<String, Object> corpo, Usuario usuario, String ipOrigem) {
        if (corpo == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Informe o evento");
        String servico = identificador(corpo.get("servico"), "servico", 80);
        String acao = identificador(corpo.get("acao"), "acao", 60).toUpperCase(Locale.ROOT);
        String entidade = identificador(corpo.get("entidade"), "entidade", 80).toLowerCase(Locale.ROOT);
        String entidadeId = opcional(corpo.get("entidade_id"), "entidade_id", 80);
        String descricao = opcional(corpo.get("descricao"), "descricao", 2000);
        Map<String, Object> detalhes = new LinkedHashMap<>();
        if (corpo.get("detalhes") instanceof Map<?, ?> mapa) {
            mapa.forEach((k, v) -> detalhes.put(String.valueOf(k), v));
        } else if (corpo.get("detalhes") != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "O campo detalhes deve ser um objeto JSON");
        }
        EventoAuditoria evento = new EventoAuditoria(UUID.randomUUID(), servico, acao, entidade, entidadeId,
            usuario.email(), descricao, detalhes, ipOrigem, OffsetDateTime.now(relogio));
        repositorio.registrar(evento);
        return comoMapa(evento);
    }

    /** Evento gerado por este próprio serviço (ex.: emissão de relatório). */
    public void registrarInterno(String acao, String entidade, String entidadeId, Usuario usuario,
                                 String descricao, Map<String, Object> detalhes) {
        repositorio.registrar(new EventoAuditoria(UUID.randomUUID(), "clima-relatorios-service", acao, entidade,
            entidadeId, usuario.email(), descricao, detalhes, null, OffsetDateTime.now(relogio)));
    }

    public Map<String, Object> listar(EventoAuditoria.Filtro filtro, int pagina, int tamanho, Usuario usuario) {
        exigirAdministrador(usuario);
        int paginaValida = Math.max(0, pagina);
        int tamanhoValido = Math.min(Math.max(1, tamanho), TAMANHO_MAXIMO_PAGINA);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("pagina", paginaValida);
        r.put("tamanho", tamanhoValido);
        r.put("total", repositorio.contar(filtro));
        r.put("itens", repositorio.listar(filtro, paginaValida, tamanhoValido));
        return r;
    }

    /** Últimos eventos para o relatório administrativo de auditoria. */
    public List<Map<String, Object>> recentes(int limite) {
        return repositorio.listar(EventoAuditoria.Filtro.vazio(), 0, limite);
    }

    /** Histórico de uma entidade: liberado para ADMINISTRADOR e COLABORADOR. */
    public List<Map<String, Object>> historicoDaEntidade(String entidade, String entidadeId, Usuario usuario) {
        if (!usuario.decisor()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Histórico disponível apenas para ADMINISTRADOR ou COLABORADOR");
        }
        return repositorio.historicoDaEntidade(entidade.toLowerCase(Locale.ROOT), entidadeId);
    }

    static void exigirAdministrador(Usuario usuario) {
        if (!usuario.administrador()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Registros de auditoria disponíveis apenas para ADMINISTRADOR");
        }
    }

    private static String identificador(Object valor, String campo, int maximo) {
        String s = opcional(valor, campo, maximo);
        if (s == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Campo obrigatório: " + campo);
        if (!IDENTIFICADOR.matcher(s).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Campo " + campo + " aceita apenas letras, números e _ . : -");
        }
        return s;
    }

    private static String opcional(Object valor, String campo, int maximo) {
        String s = Objects.toString(valor, "").trim();
        if (s.isEmpty()) return null;
        if (s.length() > maximo) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Campo " + campo + " excede " + maximo + " caracteres");
        }
        return s;
    }

    private static Map<String, Object> comoMapa(EventoAuditoria e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", e.id());
        m.put("ocorrido_em", e.ocorridoEm());
        m.put("servico", e.servico());
        m.put("acao", e.acao());
        m.put("entidade", e.entidade());
        m.put("entidade_id", e.entidadeId());
        m.put("responsavel", e.responsavel());
        m.put("descricao", e.descricao());
        m.put("detalhes", e.detalhes());
        return m;
    }
}
