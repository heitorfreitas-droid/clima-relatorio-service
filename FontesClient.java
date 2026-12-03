package br.edu.ucsal.clima.relatorios;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

/**
 * Lê os dados dos relatórios nos serviços donos de cada informação, sempre por API e com o JWT
 * do usuário que pediu o relatório. Assim cada serviço continua aplicando as próprias permissões
 * e este serviço nunca consulta tabelas de outro schema.
 */
@Component
public class FontesClient {

    private static final ParameterizedTypeReference<List<Map<String, Object>>> LISTA = new ParameterizedTypeReference<>() { };

    private final RestClient cadastro;
    private final RestClient estacoes;
    private final RestClient tecnicos;
    private final RestClient solicitacoes;
    private final RestClient reservas;

    public FontesClient(RestClient.Builder builder,
                        @Value("${app.fontes.cadastro-url}") String cadastroUrl,
                        @Value("${app.fontes.estacoes-url}") String estacoesUrl,
                        @Value("${app.fontes.tecnicos-url}") String tecnicosUrl,
                        @Value("${app.fontes.solicitacoes-url}") String solicitacoesUrl,
                        @Value("${app.fontes.reservas-url}") String reservasUrl) {
        JdkClientHttpRequestFactory fabrica = new JdkClientHttpRequestFactory(
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build());
        fabrica.setReadTimeout(Duration.ofSeconds(20));
        this.cadastro = builder.clone().baseUrl(cadastroUrl).requestFactory(fabrica).build();
        this.estacoes = builder.clone().baseUrl(estacoesUrl).requestFactory(fabrica).build();
        this.tecnicos = builder.clone().baseUrl(tecnicosUrl).requestFactory(fabrica).build();
        this.solicitacoes = builder.clone().baseUrl(solicitacoesUrl).requestFactory(fabrica).build();
        this.reservas = builder.clone().baseUrl(reservasUrl).requestFactory(fabrica).build();
    }

    /** Cadastro administrativo completo (ogms, dmcs ou redes), inclusive registros inativos. */
    public List<Map<String, Object>> cadastros(String chave, String token) {
        return listar(cadastro, "Cadastro Institucional", "/api/v1/admin/cadastros/" + chave, token);
    }

    /** Catálogo de redes ativas (id, sigla, dmc_id), usado para nomear redes e filtrar por DMC. */
    public List<Map<String, Object>> redesAtivas(String token) {
        return listar(cadastro, "Cadastro Institucional", "/api/v1/catalogos/redes", token);
    }

    public List<Map<String, Object>> estacoes(String token) {
        return listar(estacoes, "Estações", "/api/v1/estacoes", token);
    }

    public List<Map<String, Object>> tecnicos(String token) {
        return listar(tecnicos, "Técnicos", "/api/v1/tecnicos", token);
    }

    /** tipo = "uso" ou "instalacao", conforme o contrato do serviço de Solicitações. */
    public List<Map<String, Object>> solicitacoes(String tipo, String token) {
        return listar(solicitacoes, "Solicitações", "/api/v1/solicitacoes/" + tipo, token);
    }

    public List<Map<String, Object>> meuPerfilSolicitante(String token) {
        return listar(solicitacoes, "Solicitações", "/api/v1/solicitacoes/meu-perfil", token);
    }

    public List<Map<String, Object>> reservas(String token) {
        return listar(reservas, "Reservas", "/api/v1/reservas", token);
    }

    private static List<Map<String, Object>> listar(RestClient client, String fonte, String caminho, String token) {
        try {
            List<Map<String, Object>> r = client.get().uri(caminho)
                .header(HttpHeaders.AUTHORIZATION, token)
                .retrieve().body(LISTA);
            return r == null ? List.of() : r;
        } catch (HttpStatusCodeException e) {
            int codigo = e.getStatusCode().value();
            if (codigo == 401 || codigo == 403) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Sem permissão para consultar o serviço de " + fonte);
            }
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                "O serviço de " + fonte + " respondeu HTTP " + codigo + "; relatório não gerado");
        } catch (RestClientException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "Serviço de " + fonte + " indisponível; relatório não gerado");
        }
    }
}
