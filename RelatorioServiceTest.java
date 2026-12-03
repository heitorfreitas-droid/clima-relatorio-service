package br.edu.ucsal.clima.relatorios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class RelatorioServiceTest {

    private static final String TOKEN = "Bearer token";
    private static final String DMC_A = "aaaaaaaa-0000-0000-0000-000000000000";
    private static final String DMC_B = "bbbbbbbb-0000-0000-0000-000000000000";

    private final Usuario admin = new Usuario("admin@clima.local", Set.of("ADMINISTRADOR"));
    private final Usuario colaborador = new Usuario("colab@clima.local", Set.of("COLABORADOR"));
    private final Usuario usuario = new Usuario("ana@clima.local", Set.of("USUARIO"));

    @Mock FontesClient fontes;
    @Mock AuditoriaService auditoria;
    RelatorioService servico;

    @BeforeEach
    void preparar() {
        servico = new RelatorioService(fontes, auditoria,
            Clock.fixed(Instant.parse("2026-12-02T13:00:00Z"), ZoneOffset.UTC));
    }

    @Test
    void relatorioDeEstacoesTrazCadastroComSiglaDaRedeERegistraAuditoria() {
        when(fontes.estacoes(TOKEN)).thenReturn(List.of(
            Map.of("id", "e1", "sigla", "EST-01", "nome", "Centro", "tipo", "AUTOMATICA", "status", "DISPONIVEL", "rede_id", "r1")));
        when(fontes.redesAtivas(TOKEN)).thenReturn(List.of(Map.of("id", "r1", "sigla", "REDE-SSA", "dmc_id", DMC_A)));

        Relatorio r = servico.gerar("estacoes", "pdf", admin, TOKEN);

        assertEquals(1, r.totalRegistros());
        assertEquals("REDE-SSA", r.linhas().get(0).get("rede"));
        assertEquals("EST-01", r.linhas().get(0).get("sigla"));
        assertEquals(r.colunas(), List.copyOf(r.linhas().get(0).keySet()));
        verify(auditoria).registrarInterno(eq("RELATORIO_EMITIDO"), eq("relatorio"), eq("estacoes"), eq(admin), anyString(),
            eq(Map.of("formato", "pdf", "total_registros", 1)));
    }

    @Test
    void colaboradorVeApenasEstacoesDasRedesDoSeuDmc() {
        when(fontes.estacoes(TOKEN)).thenReturn(List.of(
            Map.of("id", "e1", "sigla", "EST-A", "rede_id", "r1"),
            Map.of("id", "e2", "sigla", "EST-B", "rede_id", "r2")));
        when(fontes.redesAtivas(TOKEN)).thenReturn(List.of(
            Map.of("id", "r1", "sigla", "REDE-A", "dmc_id", DMC_A),
            Map.of("id", "r2", "sigla", "REDE-B", "dmc_id", DMC_B)));
        when(fontes.tecnicos(TOKEN)).thenReturn(List.of(
            Map.of("email", "colab@clima.local", "status", "ATIVO", "dmc_id", DMC_A)));

        Relatorio r = servico.gerar("estacoes", "csv", colaborador, TOKEN);

        assertEquals(1, r.totalRegistros());
        assertEquals("EST-A", r.linhas().get(0).get("sigla"));
    }

    @Test
    void usuarioComumNaoGeraRelatorioDoCadastroDeEstacoes() {
        var e = assertThrows(ResponseStatusException.class, () -> servico.gerar("estacoes", "pdf", usuario, TOKEN));

        assertEquals(HttpStatus.FORBIDDEN, e.getStatusCode());
        verifyNoInteractions(fontes);
        verify(auditoria, never()).registrarInterno(anyString(), anyString(), anyString(), any(), anyString(), any());
    }

    @Test
    void relatoriosAdministrativosSaoExclusivosDoAdministrador() {
        for (String tipo : List.of("ogms", "dmcs", "redes", "tecnicos", "auditoria")) {
            var e = assertThrows(ResponseStatusException.class, () -> servico.gerar(tipo, "csv", colaborador, TOKEN));
            assertEquals(HttpStatus.FORBIDDEN, e.getStatusCode(), tipo);
        }
    }

    @Test
    void usuarioComumVeApenasAsSolicitacoesQueAbriu() {
        when(fontes.solicitacoes("uso", TOKEN)).thenReturn(List.of(
            Map.of("id", "p1", "solicitante_id", "meu-perfil", "estacao_id", "e1", "status", "APROVADA"),
            Map.of("id", "p2", "solicitante_id", "outro-perfil", "estacao_id", "e1", "status", "PENDENTE")));
        when(fontes.meuPerfilSolicitante(TOKEN)).thenReturn(List.of(Map.of("id", "meu-perfil")));
        when(fontes.estacoes(TOKEN)).thenReturn(List.of(Map.of("id", "e1", "sigla", "EST-01", "nome", "Centro")));

        Relatorio r = servico.gerar("uso", "csv", usuario, TOKEN);

        assertEquals(1, r.totalRegistros());
        assertEquals("p1", r.linhas().get(0).get("id"));
        assertEquals("EST-01 - Centro", r.linhas().get(0).get("estacao"));
    }

    @Test
    void relatorioSaiMesmoSemONomeDaEstacaoSeOServicoDeEstacoesFalhar() {
        when(fontes.solicitacoes("instalacao", TOKEN)).thenReturn(List.of(
            Map.of("id", "p1", "estacao_id", "e1", "status", "INSTALADA")));
        when(fontes.estacoes(TOKEN)).thenThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE));

        Relatorio r = servico.gerar("instalacoes", "json", admin, TOKEN);

        assertEquals("e1", r.linhas().get(0).get("estacao"));
    }

    @Test
    void resultadoDasSolicitacoesTotalizaPorStatusComPercentual() {
        when(fontes.solicitacoes("uso", TOKEN)).thenReturn(List.of(
            Map.of("status", "APROVADA"), Map.of("status", "APROVADA"), Map.of("status", "APROVADA"), Map.of("status", "REPROVADA")));
        when(fontes.solicitacoes("instalacao", TOKEN)).thenReturn(List.of());

        Relatorio r = servico.gerar("resultado-solicitacoes", "pdf", colaborador, TOKEN);

        Map<String, Object> aprovadas = linha(r, "Uso de estação", "APROVADA");
        Map<String, Object> reprovadas = linha(r, "Uso de estação", "REPROVADA");
        Map<String, Object> total = linha(r, "Uso de estação", "TOTAL");
        assertEquals(3L, aprovadas.get("total"));
        assertEquals(new BigDecimal("75.0"), aprovadas.get("percentual"));
        assertEquals(new BigDecimal("25.0"), reprovadas.get("percentual"));
        assertEquals(4L, total.get("total"));
        assertEquals(0L, linha(r, "Instalação de sensor/software", "TOTAL").get("total"));
    }

    @Test
    void tipoDeRelatorioInexistenteRetorna404() {
        var e = assertThrows(ResponseStatusException.class, () -> servico.gerar("senhas", "csv", admin, TOKEN));
        assertEquals(HttpStatus.NOT_FOUND, e.getStatusCode());
    }

    @Test
    void listaDeRelatoriosDisponiveisRespeitaOPerfil() {
        List<String> doUsuario = servico.disponiveis(usuario).stream().map(m -> m.get("tipo").toString()).toList();
        List<String> doAdmin = servico.disponiveis(admin).stream().map(m -> m.get("tipo").toString()).toList();

        assertTrue(doUsuario.containsAll(List.of("uso", "instalacoes", "resultado-solicitacoes", "reservas")));
        assertFalse(doUsuario.contains("estacoes"));
        assertFalse(doUsuario.contains("auditoria"));
        assertEquals(RelatorioService.TIPOS.keySet().stream().toList(), doAdmin);
    }

    private static Map<String, Object> linha(Relatorio r, String tipo, String status) {
        return r.linhas().stream()
            .filter(l -> tipo.equals(l.get("tipo")) && status.equals(l.get("status")))
            .findFirst().orElseThrow(() -> new AssertionError("Linha ausente: " + tipo + "/" + status));
    }
}
