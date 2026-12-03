package br.edu.ucsal.clima.relatorios;

import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auditoria")
public class AuditoriaController {

    private final AuditoriaService auditoria;

    public AuditoriaController(AuditoriaService auditoria) {
        this.auditoria = auditoria;
    }

    /** Os microsserviços enviam aqui as operações relevantes (criação, aprovação, cancelamento etc.). */
    @PostMapping("/eventos")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> registrar(@RequestBody Map<String, Object> corpo, Authentication a, HttpServletRequest req) {
        return auditoria.registrarEventoExterno(corpo, Usuario.de(a), ipOrigem(req));
    }

    /** Consulta paginada com filtros; datas no formato AAAA-MM-DD (o "ate" inclui o dia inteiro). */
    @GetMapping
    public Map<String, Object> listar(@RequestParam(required = false) String servico,
                                      @RequestParam(required = false) String acao,
                                      @RequestParam(required = false) String entidade,
                                      @RequestParam(required = false) String entidadeId,
                                      @RequestParam(required = false) String responsavel,
                                      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate de,
                                      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate ate,
                                      @RequestParam(defaultValue = "0") int pagina,
                                      @RequestParam(defaultValue = "50") int tamanho,
                                      Authentication a) {
        ZoneId zona = ZoneId.systemDefault();
        OffsetDateTime inicio = de == null ? null : de.atStartOfDay(zona).toOffsetDateTime();
        OffsetDateTime fim = ate == null ? null : ate.plusDays(1).atStartOfDay(zona).toOffsetDateTime();
        var filtro = new EventoAuditoria.Filtro(vazioParaNulo(servico), maiuscula(acao), minuscula(entidade),
            vazioParaNulo(entidadeId), vazioParaNulo(responsavel), inicio, fim);
        return auditoria.listar(filtro, pagina, tamanho, Usuario.de(a));
    }

    /** Linha do tempo de um registro, ex.: GET /api/v1/auditoria/reserva/{id}. */
    @GetMapping("/{entidade}/{entidadeId}")
    public List<Map<String, Object>> historico(@PathVariable String entidade, @PathVariable String entidadeId, Authentication a) {
        return auditoria.historicoDaEntidade(entidade, entidadeId, Usuario.de(a));
    }

    private static String ipOrigem(HttpServletRequest req) {
        String encaminhado = req.getHeader("X-Forwarded-For");
        String ip = encaminhado != null && !encaminhado.isBlank() ? encaminhado.split(",")[0].trim() : req.getRemoteAddr();
        return ip != null && ip.length() > 64 ? ip.substring(0, 64) : ip;
    }

    private static String vazioParaNulo(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String maiuscula(String s) {
        String v = vazioParaNulo(s);
        return v == null ? null : v.toUpperCase();
    }

    private static String minuscula(String s) {
        String v = vazioParaNulo(s);
        return v == null ? null : v.toLowerCase();
    }
}
