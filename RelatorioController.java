package br.edu.ucsal.clima.relatorios;

import java.util.List;
import java.util.Map;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Mesmas URLs que o frontend já usa (/api/v1/relatorios/{tipo}.pdf e .csv), mais a versão JSON
 * e a lista de relatórios disponíveis para o perfil.
 */
@RestController
@RequestMapping("/api/v1/relatorios")
public class RelatorioController {

    private final RelatorioService servico;
    private final CsvExporter csv;
    private final PdfExporter pdf;

    public RelatorioController(RelatorioService servico, CsvExporter csv, PdfExporter pdf) {
        this.servico = servico;
        this.csv = csv;
        this.pdf = pdf;
    }

    @GetMapping
    public List<Map<String, Object>> disponiveis(Authentication a) {
        return servico.disponiveis(Usuario.de(a));
    }

    @GetMapping("/{tipo}.json")
    public Relatorio json(@PathVariable String tipo, Authentication a, @RequestHeader(HttpHeaders.AUTHORIZATION) String token) {
        return servico.gerar(tipo, "json", Usuario.de(a), token);
    }

    @GetMapping("/{tipo}.csv")
    public ResponseEntity<byte[]> csv(@PathVariable String tipo, Authentication a,
                                      @RequestHeader(HttpHeaders.AUTHORIZATION) String token) {
        Relatorio r = servico.gerar(tipo, "csv", Usuario.de(a), token);
        return arquivo(csv.gerar(r), "clima-" + tipo + ".csv", MediaType.parseMediaType("text/csv;charset=UTF-8"));
    }

    @GetMapping("/{tipo}.pdf")
    public ResponseEntity<byte[]> pdf(@PathVariable String tipo, Authentication a,
                                      @RequestHeader(HttpHeaders.AUTHORIZATION) String token) {
        Relatorio r = servico.gerar(tipo, "pdf", Usuario.de(a), token);
        return arquivo(pdf.gerar(r), "clima-" + tipo + ".pdf", MediaType.APPLICATION_PDF);
    }

    private static ResponseEntity<byte[]> arquivo(byte[] conteudo, String nome, MediaType tipo) {
        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(nome).build().toString())
            .contentType(tipo)
            .body(conteudo);
    }
}
