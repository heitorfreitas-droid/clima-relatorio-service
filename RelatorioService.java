package br.edu.ucsal.clima.relatorios;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Regras do Microsserviço 7 - Relatórios.
 * Cada relatório busca os dados no serviço dono deles, aplica o recorte do perfil do usuário
 * e registra a emissão na trilha de auditoria.
 */
@Service
public class RelatorioService {

    enum Acesso { TODOS, DECISOR, ADMINISTRADOR }

    record Definicao(String titulo, Acesso acesso, List<String> colunas) { }

    /** Catálogo de relatórios. Lista de colunas vazia = todas as colunas que a fonte devolver. */
    static final Map<String, Definicao> TIPOS = new LinkedHashMap<>();

    static {
        TIPOS.put("estacoes", new Definicao("Cadastro de estações meteorológicas", Acesso.DECISOR, List.of(
            "sigla", "nome", "tipo", "status", "capacidade", "latitude", "longitude", "rede", "descricao",
            "motivo_inativacao", "criado_em", "atualizado_em")));
        TIPOS.put("uso", new Definicao("Solicitações de uso de estação", Acesso.TODOS, List.of(
            "id", "nome_usuario", "estacao", "data_uso", "hora_inicial", "hora_final", "status",
            "justificativa_reprovacao", "decidido_por", "decidido_em", "reserva_id", "data_solicitacao")));
        TIPOS.put("instalacoes", new Definicao("Solicitações de instalação de sensores e softwares", Acesso.TODOS, List.of(
            "id", "nome_usuario", "estacao", "item_tipo", "sensor", "nome_software", "tipo_software", "status",
            "justificativa_reprovacao", "decidido_por", "decidido_em", "data_solicitacao")));
        TIPOS.put("resultado-solicitacoes", new Definicao("Resultado das solicitações", Acesso.TODOS, List.of(
            "tipo", "status", "total", "percentual")));
        TIPOS.put("reservas", new Definicao("Reservas de estações", Acesso.TODOS, List.of(
            "id", "estacao", "data_uso", "hora_inicial", "hora_final", "status", "solicitante_nome",
            "solicitante_email", "motivo_cancelamento", "criado_por", "criado_em")));
        TIPOS.put("ogms", new Definicao("Órgãos Gestores de Meteorologia (OGM)", Acesso.ADMINISTRADOR, List.of()));
        TIPOS.put("dmcs", new Definicao("Departamentos de Meteorologia e Climatologia (DMC)", Acesso.ADMINISTRADOR, List.of()));
        TIPOS.put("redes", new Definicao("Redes de monitoramento", Acesso.ADMINISTRADOR, List.of()));
        TIPOS.put("tecnicos", new Definicao("Técnicos e usuários", Acesso.ADMINISTRADOR, List.of(
            "matricula", "nome", "email", "telefone", "dmc_id", "perfis", "status", "motivo_inativacao", "criado_em")));
        TIPOS.put("auditoria", new Definicao("Registros de auditoria (últimos 1000 eventos)", Acesso.ADMINISTRADOR, List.of(
            "ocorrido_em", "servico", "acao", "entidade", "entidade_id", "responsavel", "descricao", "detalhes")));
    }

    private final FontesClient fontes;
    private final AuditoriaService auditoria;
    private final Clock relogio;

    public RelatorioService(FontesClient fontes, AuditoriaService auditoria, Clock relogio) {
        this.fontes = fontes;
        this.auditoria = auditoria;
        this.relogio = relogio;
    }

    /** Relatórios que o perfil do usuário pode emitir. */
    public List<Map<String, Object>> disponiveis(Usuario usuario) {
        List<Map<String, Object>> r = new ArrayList<>();
        TIPOS.forEach((tipo, d) -> {
            if (permitido(d, usuario)) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("tipo", tipo);
                item.put("titulo", d.titulo());
                item.put("formatos", List.of("json", "csv", "pdf"));
                r.add(item);
            }
        });
        return r;
    }

    public Relatorio gerar(String tipo, String formato, Usuario usuario, String token) {
        Definicao definicao = TIPOS.get(tipo);
        if (definicao == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Relatório inexistente: " + tipo);
        if (!permitido(definicao, usuario)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Relatório não permitido ao seu perfil");
        }
        List<Map<String, Object>> dados = switch (tipo) {
            case "estacoes" -> estacoes(usuario, token);
            case "uso" -> comNomeDaEstacao(pedidosVisiveis("uso", usuario, token), token);
            case "instalacoes" -> comNomeDaEstacao(pedidosVisiveis("instalacao", usuario, token), token);
            case "resultado-solicitacoes" -> resultadoSolicitacoes(usuario, token);
            case "reservas" -> comNomeDaEstacao(fontes.reservas(token), token);
            case "ogms", "dmcs", "redes" -> fontes.cadastros(tipo, token);
            case "tecnicos" -> fontes.tecnicos(token);
            case "auditoria" -> auditoria.recentes(1000);
            default -> throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Relatório inexistente: " + tipo);
        };
        List<String> colunas = definicao.colunas().isEmpty() ? todasAsColunas(dados) : definicao.colunas();
        List<Map<String, Object>> linhas = dados.stream().map(d -> projetar(d, colunas)).toList();

        Map<String, Object> detalhes = new LinkedHashMap<>();
        detalhes.put("formato", formato);
        detalhes.put("total_registros", linhas.size());
        auditoria.registrarInterno("RELATORIO_EMITIDO", "relatorio", tipo, usuario,
            "Relatório '" + definicao.titulo() + "' emitido em " + formato.toUpperCase(), detalhes);

        return new Relatorio(tipo, definicao.titulo(), usuario.email(), OffsetDateTime.now(relogio), colunas, linhas);
    }

    // ------------------------------------------------------------------ relatórios

    /** ADMINISTRADOR vê todas as estações; COLABORADOR só as das redes do DMC em que atua. */
    private List<Map<String, Object>> estacoes(Usuario usuario, String token) {
        List<Map<String, Object>> estacoes = fontes.estacoes(token);
        Map<String, Map<String, Object>> redes = usuario.administrador()
            ? tentar(() -> porId(fontes.redesAtivas(token)), Map.of())
            : porId(fontes.redesAtivas(token));
        if (!usuario.administrador()) {
            String dmc = dmcDoColaborador(usuario, token);
            if (dmc == null) return List.of();
            estacoes = estacoes.stream()
                .filter(e -> {
                    Map<String, Object> rede = redes.get(String.valueOf(e.get("rede_id")));
                    return rede != null && dmc.equalsIgnoreCase(String.valueOf(rede.get("dmc_id")));
                })
                .toList();
        }
        List<Map<String, Object>> r = new ArrayList<>();
        for (Map<String, Object> e : estacoes) {
            Map<String, Object> copia = new LinkedHashMap<>(e);
            Map<String, Object> rede = redes.get(String.valueOf(e.get("rede_id")));
            copia.put("rede", rede == null ? e.get("rede_id") : rede.get("sigla"));
            r.add(copia);
        }
        return r;
    }

    /** Totais e percentuais por status, separados por tipo de solicitação. */
    private List<Map<String, Object>> resultadoSolicitacoes(Usuario usuario, String token) {
        List<Map<String, Object>> linhas = new ArrayList<>();
        resumir("Uso de estação", pedidosVisiveis("uso", usuario, token), linhas);
        resumir("Instalação de sensor/software", pedidosVisiveis("instalacao", usuario, token), linhas);
        return linhas;
    }

    private static void resumir(String tipo, List<Map<String, Object>> pedidos, List<Map<String, Object>> destino) {
        Map<String, Long> porStatus = new TreeMap<>();
        for (Map<String, Object> p : pedidos) {
            porStatus.merge(Objects.toString(p.get("status"), "SEM_STATUS"), 1L, Long::sum);
        }
        long total = pedidos.size();
        porStatus.forEach((status, qtd) -> destino.add(linhaResumo(tipo, status, qtd, total)));
        destino.add(linhaResumo(tipo, "TOTAL", total, total));
    }

    private static Map<String, Object> linhaResumo(String tipo, String status, long qtd, long total) {
        Map<String, Object> l = new LinkedHashMap<>();
        l.put("tipo", tipo);
        l.put("status", status);
        l.put("total", qtd);
        l.put("percentual", total == 0 ? BigDecimal.ZERO.setScale(1)
            : BigDecimal.valueOf(qtd * 100.0 / total).setScale(1, RoundingMode.HALF_UP));
        return l;
    }

    /** Decisores veem todas as solicitações; USUARIO vê apenas as que ele mesmo abriu. */
    private List<Map<String, Object>> pedidosVisiveis(String tipo, Usuario usuario, String token) {
        List<Map<String, Object>> pedidos = fontes.solicitacoes(tipo, token);
        if (usuario.decisor()) return pedidos;
        List<Map<String, Object>> perfil = fontes.meuPerfilSolicitante(token);
        if (perfil.isEmpty() || perfil.get(0).get("id") == null) return List.of();
        String meuId = perfil.get(0).get("id").toString();
        return pedidos.stream().filter(p -> meuId.equalsIgnoreCase(String.valueOf(p.get("solicitante_id")))).toList();
    }

    // ------------------------------------------------------------------ apoio

    private List<Map<String, Object>> comNomeDaEstacao(List<Map<String, Object>> registros, String token) {
        if (registros.isEmpty()) return registros;
        // O nome é só complemento: se o serviço de Estações falhar, o relatório sai com o id.
        Map<String, Map<String, Object>> estacoes = tentar(() -> porId(fontes.estacoes(token)), Map.of());
        List<Map<String, Object>> r = new ArrayList<>();
        for (Map<String, Object> registro : registros) {
            Map<String, Object> copia = new LinkedHashMap<>(registro);
            Map<String, Object> estacao = estacoes.get(String.valueOf(registro.get("estacao_id")));
            copia.put("estacao", estacao == null ? registro.get("estacao_id") : estacao.get("sigla") + " - " + estacao.get("nome"));
            r.add(copia);
        }
        return r;
    }

    private String dmcDoColaborador(Usuario usuario, String token) {
        return fontes.tecnicos(token).stream()
            .filter(t -> usuario.email().equalsIgnoreCase(String.valueOf(t.get("email"))))
            .filter(t -> "ATIVO".equals(t.get("status")))
            .map(t -> t.get("dmc_id"))
            .filter(Objects::nonNull)
            .map(Object::toString)
            .findFirst().orElse(null);
    }

    private static boolean permitido(Definicao d, Usuario usuario) {
        return switch (d.acesso()) {
            case TODOS -> true;
            case DECISOR -> usuario.decisor();
            case ADMINISTRADOR -> usuario.administrador();
        };
    }

    private static Map<String, Map<String, Object>> porId(List<Map<String, Object>> registros) {
        Map<String, Map<String, Object>> m = new HashMap<>();
        for (Map<String, Object> r : registros) {
            if (r.get("id") != null) m.put(r.get("id").toString(), r);
        }
        return m;
    }

    private static List<String> todasAsColunas(List<Map<String, Object>> dados) {
        Set<String> colunas = new LinkedHashSet<>();
        dados.forEach(d -> colunas.addAll(d.keySet()));
        return List.copyOf(colunas);
    }

    private static Map<String, Object> projetar(Map<String, Object> dado, List<String> colunas) {
        Map<String, Object> linha = new LinkedHashMap<>();
        for (String coluna : colunas) linha.put(coluna, dado.get(coluna));
        return linha;
    }

    private static <T> T tentar(Supplier<T> fonte, T padrao) {
        try {
            return fonte.get();
        } catch (ResponseStatusException e) {
            return padrao;
        }
    }
}
