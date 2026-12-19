package com.mycompany.appfilomena;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import com.mycompany.appfilomena.util.RelatorioBoletosPdf;
import com.mycompany.appfilomena.util.RelatorioBoletosPdf.*;
import java.nio.file.*;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class RelatorioBoletosPdfTest {
    private String gerar(DadosFechamentoPdf dados, int minimo) throws Exception {
        Path arquivo = Files.createTempDirectory("filomena-relatorio").resolve("teste.pdf");
        RelatorioBoletosPdf.gerar(dados, arquivo);
        assertTrue(Files.size(arquivo) > 5);
        try (var entrada = Files.newInputStream(arquivo)) {
            assertEquals("%PDF-", new String(entrada.readNBytes(5), java.nio.charset.StandardCharsets.US_ASCII));
        }
        try (PdfReader pdf = new PdfReader(arquivo.toString())) {
            assertTrue(pdf.getNumberOfPages() >= minimo);
            PdfTextExtractor extrator = new PdfTextExtractor(pdf);
            StringBuilder texto = new StringBuilder();
            for (int i = 1; i <= pdf.getNumberOfPages(); i++) {
                String pagina = extrator.getTextFromPage(i);
                assertTrue(pagina.contains("Página " + i));
                texto.append(pagina);
            }
            return texto.toString();
        }
    }

    @Test public void relatorioComAcentos() throws Exception {
        String texto = gerar(new DadosFechamentoPdf(2, "20/05/2026", "18:05", 123456, 20000, 143456,
                List.of(new Lancamento("DEPÓSITO", 12000), new Lancamento("BOLETOS DE CRÉDITO", 8000),
                        new Lancamento("IGNORAR", 0)),
                List.of(new Lancamento("AÇAIÃO", 100000), new Lancamento("MERCADINHO", 23456))), 1);
        for (String parte : List.of("DEPÓSITO", "BOLETOS DE CRÉDITO", "AÇAIÃO", "MERCADINHO",
                "Total estabelecimentos", "1.434,56", "Laticínios")) assertTrue(parte, texto.contains(parte));
        assertTrue(texto.contains("20/05/2026 às 18:05"));
        assertFalse(texto.contains("IGNORAR"));
    }

    @Test public void relatorioVazio() throws Exception {
        String texto = gerar(new DadosFechamentoPdf(3, "01/06/2026", 0, 0, 0, List.of(), List.of()), 1);
        assertTrue(texto.contains("Nenhum crédito lançado neste fechamento."));
        assertFalse(texto.contains("01/06/2026 às"));
        assertTrue(texto.contains("Nenhum estabelecimento registrado."));
    }

    @Test public void variasPaginas() throws Exception {
        var itens = Collections.nCopies(100, new Lancamento("Padaria São João", 123));
        String texto = gerar(new DadosFechamentoPdf(4, "10/06/2026", 12300, 0, 12300, List.of(), itens), 2);
        assertEquals(100, texto.split("Padaria São João", -1).length - 1);
    }
}
