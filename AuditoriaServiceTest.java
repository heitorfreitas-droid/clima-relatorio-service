package br.edu.ucsal.clima.relatorios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class AuditoriaServiceTest {

    private final Usuario admin = new Usuario("admin@clima.local", Set.of("ADMINISTRADOR"));
    private final Usuario colaborador = new Usuario("colab@clima.local", Set.of("COLABORADOR"));
    private final Usuario usuario = new Usuario("ana@clima.local", Set.of("USUARIO"));

    @Mock AuditoriaRepository repositorio;
    AuditoriaService servico;

    @BeforeEach
    void preparar() {
        servico = new AuditoriaService(repositorio, Clock.fixed(Instant.parse("2026-12-02T13:00:00Z"), ZoneOffset.UTC));
    }

    @Test
    void responsavelVemDoTokenENaoDoCorpo() {
        Map<String, Object> corpo = evento();
        corpo.put("responsavel", "alguem.importante@clima.local");

        servico.registrarEventoExterno(corpo, colaborador, "10.0.0.5");

        ArgumentCaptor<EventoAuditoria> salvo = ArgumentCaptor.forClass(EventoAuditoria.class);
        verify(repositorio).registrar(salvo.capture());
        assertEquals("colab@clima.local", salvo.getValue().responsavel());
        assertEquals("RESERVA_CRIADA", salvo.getValue().acao());
        assertEquals("reserva", salvo.getValue().entidade());
        assertEquals("10.0.0.5", salvo.getValue().ipOrigem());
        assertEquals("2026-12-02T13:00Z", salvo.getValue().ocorridoEm().toString());
    }

    @Test
    void acaoENormalizadaParaMaiusculas() {
        Map<String, Object> corpo = evento();
        corpo.put("acao", "reserva_cancelada");

        Map<String, Object> r = servico.registrarEventoExterno(corpo, usuario, null);

        assertEquals("RESERVA_CANCELADA", r.get("acao"));
    }

    @Test
    void eventoSemCamposObrigatoriosOuComCaracteresInvalidosERecusado() {
        Map<String, Object> semAcao = evento();
        semAcao.remove("acao");
        Map<String, Object> entidadeInvalida = evento();
        entidadeInvalida.put("entidade", "reserva; DROP TABLE x");
        Map<String, Object> detalhesInvalidos = evento();
        detalhesInvalidos.put("detalhes", "texto solto");

        for (Map<String, Object> corpo : List.of(semAcao, entidadeInvalida, detalhesInvalidos)) {
            var e = assertThrows(ResponseStatusException.class, () -> servico.registrarEventoExterno(corpo, admin, null));
            assertEquals(HttpStatus.BAD_REQUEST, e.getStatusCode());
        }
        verify(repositorio, never()).registrar(any());
    }

    @Test
    void consultaDaAuditoriaExclusivaDoAdministrador() {
        var e = assertThrows(ResponseStatusException.class,
            () -> servico.listar(EventoAuditoria.Filtro.vazio(), 0, 50, colaborador));
        assertEquals(HttpStatus.FORBIDDEN, e.getStatusCode());
        verifyNoInteractions(repositorio);
    }

    @Test
    void consultaLimitaTamanhoDaPagina() {
        when(repositorio.contar(any())).thenReturn(5000L);
        when(repositorio.listar(any(), anyInt(), anyInt())).thenReturn(List.of());

        Map<String, Object> r = servico.listar(EventoAuditoria.Filtro.vazio(), -3, 10_000, admin);

        assertEquals(0, r.get("pagina"));
        assertEquals(200, r.get("tamanho"));
        assertEquals(5000L, r.get("total"));
        verify(repositorio).listar(any(), eq(0), eq(200));
    }

    @Test
    void historicoDeEntidadeLiberadoParaColaboradorMasNaoParaUsuario() {
        servico.historicoDaEntidade("Reserva", "abc", colaborador);
        verify(repositorio).historicoDaEntidade("reserva", "abc");

        var e = assertThrows(ResponseStatusException.class, () -> servico.historicoDaEntidade("reserva", "abc", usuario));
        assertEquals(HttpStatus.FORBIDDEN, e.getStatusCode());
    }

    private static Map<String, Object> evento() {
        Map<String, Object> corpo = new HashMap<>();
        corpo.put("servico", "clima-reservas-service");
        corpo.put("acao", "RESERVA_CRIADA");
        corpo.put("entidade", "reserva");
        corpo.put("entidade_id", "6f1c0b9e-0000-0000-0000-000000000001");
        corpo.put("descricao", "Reserva criada");
        corpo.put("detalhes", Map.of("estacao_id", "e1"));
        return corpo;
    }
}
