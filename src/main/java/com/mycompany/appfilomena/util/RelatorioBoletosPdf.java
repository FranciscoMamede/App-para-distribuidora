package com.mycompany.appfilomena.util;

import com.lowagie.text.*;
import com.lowagie.text.pdf.*;
import java.awt.Color;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

public final class RelatorioBoletosPdf {
    private static final Color AZUL = new Color(0x102842), VERDE = new Color(0x126748),
            AMARELO = new Color(0xffca22), CREME = new Color(0xfff5cd),
            GELO = new Color(0xf3f6fa), CINZA = new Color(0x516579);

    private RelatorioBoletosPdf() {}

    public static final class Lancamento {
        public final String nome;
        public final long valor;

        public Lancamento(String nome, long valor) {
            this.nome = nome;
            this.valor = valor;
        }
    }

    public static final class DadosFechamentoPdf {
        public final long id, totalEstabelecimentos, totalCreditos, somaGeral;
        public final String dataFechamento, hora;

        public String dataComHora() {
            return dataFechamento + (hora == null || hora.isBlank() ? "" : " às " + hora);
        }

        public final List<Lancamento> creditos, estabelecimentos;

        public DadosFechamentoPdf(long id, String data, long totalEstabelecimentos, long totalCreditos,
                                  long somaGeral, List<Lancamento> creditos, List<Lancamento> estabelecimentos) {
            this(id, data, null, totalEstabelecimentos, totalCreditos, somaGeral, creditos, estabelecimentos);
        }

        public DadosFechamentoPdf(long id, String data, String hora, long totalEstabelecimentos, long totalCreditos,
                                  long somaGeral, List<Lancamento> creditos, List<Lancamento> estabelecimentos) {
            this.id = id;
            this.hora = hora;
            this.dataFechamento = data;
            this.totalEstabelecimentos = totalEstabelecimentos;
            this.totalCreditos = totalCreditos;
            this.somaGeral = somaGeral;
            this.creditos = creditos.stream().filter(l -> l.valor > 0).collect(Collectors.toUnmodifiableList());
            this.estabelecimentos = List.copyOf(estabelecimentos);
        }
    }

    public static String moeda(long centavos) {
        return String.format(Locale.forLanguageTag("pt-BR"), "R$ %,.2f", BigDecimal.valueOf(centavos, 2));
    }

    public static void gerar(DadosFechamentoPdf dados, Path destino) throws IOException {
        // Só substitui o arquivo escolhido após concluir o relatório.
        Path temporario = Files.createTempFile(destino.toAbsolutePath().getParent(), ".filomena-", ".pdf");
        try {
            try (var saida = Files.newOutputStream(temporario);
                 Document doc = new Document(PageSize.A4, 38, 38, 38, 54)) {
                PdfWriter writer = PdfWriter.getInstance(doc, saida);
                writer.setPageEvent(new Decoracao());
                doc.addTitle("Relatório de Fechamento de Boletos #" + dados.id);
                doc.open();
                cabecalho(doc, dados);
                PdfPTable cards = tabela(1, 1, 1);
                cards.addCell(card("Total estabelecimentos", dados.totalEstabelecimentos, AZUL, Color.WHITE));
                cards.addCell(card("Total de créditos", dados.totalCreditos, VERDE, Color.WHITE));
                cards.addCell(card("Soma geral", dados.somaGeral, AZUL, CREME));
                doc.add(cards);
                secao(doc, dados.creditos, dados.totalCreditos, true);
                secao(doc, dados.estabelecimentos, dados.totalEstabelecimentos, false);
                PdfPTable finalizacao = tabela(1, 1.4f);
                finalizacao.setWidthPercentage(56);
                finalizacao.setHorizontalAlignment(Element.ALIGN_RIGHT);
                finalizacao.addCell(celula("Soma geral", 12, true, Color.WHITE, AZUL, Element.ALIGN_LEFT));
                finalizacao.addCell(celula(moeda(dados.somaGeral), 14, true, AMARELO, AZUL, Element.ALIGN_RIGHT));
                doc.add(finalizacao);
            }
            Files.move(temporario, destino, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporario);
        }
    }

    private static Phrase texto(String valor, int tamanho, boolean negrito, Color cor) {
        return new Phrase(valor, new Font(Font.HELVETICA, tamanho, negrito ? Font.BOLD : Font.NORMAL, cor));
    }

    private static PdfPTable tabela(float... larguras) {
        PdfPTable t = new PdfPTable(larguras);
        t.setWidthPercentage(100);
        t.setSpacingBefore(16);
        return t;
    }

    private static PdfPCell celula(String valor, int tamanho, boolean negrito, Color cor, Color fundo, int alinhamento) {
        PdfPCell c = new PdfPCell(texto(valor, tamanho, negrito, cor));
        c.setBorder(Rectangle.NO_BORDER);
        c.setBackgroundColor(fundo);
        c.setHorizontalAlignment(alinhamento);
        c.setVerticalAlignment(Element.ALIGN_MIDDLE);
        c.setPadding(8);
        c.setUseAscender(true);
        c.setUseDescender(true);
        return c;
    }

    private static void cabecalho(Document doc, DadosFechamentoPdf d) throws IOException {
        URL logo = RelatorioBoletosPdf.class.getResource("/com/mycompany/appfilomena/images/logo_filomena.png");
        if (logo != null) {
            Image imagem = Image.getInstance(logo);
            imagem.scaleToFit(78, 56);
            imagem.setAlignment(Image.RIGHT | Image.TEXTWRAP);
            doc.add(imagem);
        }
        doc.add(new Paragraph(texto("Filomena — Distribuidora de Laticínios", 12, true, AZUL)));
        doc.add(new Paragraph(texto("Relatório de Fechamento de Boletos", 20, true, AZUL)));
        String emissao = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"));
        Paragraph info = new Paragraph(texto("Fechamento #" + d.id + "     |     Data do fechamento: "
                + d.dataComHora() + "     |     Emissão: " + emissao, 10, false, CINZA));
        info.setSpacingBefore(14);
        doc.add(info);
    }

    private static PdfPCell card(String titulo, long valor, Color cor, Color fundo) {
        PdfPCell c = new PdfPCell();
        c.setBorderColor(new Color(0xf0c413));
        c.setBorderWidth(1);
        c.setBackgroundColor(fundo);
        c.setPadding(12);
        c.addElement(new Paragraph(texto(titulo, 10, false, CINZA)));
        c.addElement(new Paragraph(texto(moeda(valor), 15, true, cor)));
        return c;
    }

    private static void secao(Document doc, List<Lancamento> itens, long total, boolean credito) {
        PdfPTable t = credito ? tabela(7, 3) : tabela(1, 6, 3);
        int colunas = t.getNumberOfColumns();
        Color cor = credito ? VERDE : AZUL;
        String titulo = credito ? "Detalhamento de créditos" : "Estabelecimentos vinculados (" + itens.size() + ")";
        PdfPCell faixa = celula(titulo, 13, true, AZUL, Color.WHITE, Element.ALIGN_LEFT);
        faixa.setColspan(colunas);
        t.addCell(faixa);
        if (!credito) t.addCell(celula("#", 10, true, AMARELO, AZUL, Element.ALIGN_CENTER));
        t.addCell(celula(credito ? "Tipo" : "Estabelecimento", 10, true, Color.WHITE, AZUL, Element.ALIGN_LEFT));
        t.addCell(celula("Valor", 10, true, Color.WHITE, AZUL, Element.ALIGN_RIGHT));
        t.setHeaderRows(2);
        if (itens.isEmpty()) {
            PdfPCell vazio = celula(credito ? "Nenhum crédito lançado neste fechamento."
                    : "Nenhum estabelecimento registrado.", 10, false, CINZA, GELO, Element.ALIGN_LEFT);
            vazio.setColspan(colunas);
            t.addCell(vazio);
        }
        int i = 0;
        for (Lancamento item : itens) {
            Color fundo = ++i % 2 == 0 ? GELO : Color.WHITE;
            if (!credito) t.addCell(celula(String.valueOf(i), 10, false, CINZA, fundo, Element.ALIGN_CENTER));
            t.addCell(celula(item.nome, 10, false, AZUL, fundo, Element.ALIGN_LEFT));
            t.addCell(celula(moeda(item.valor), 10, true, cor, fundo, Element.ALIGN_RIGHT));
        }
        PdfPCell subtotal = celula(credito ? "Subtotal de créditos" : "Total estabelecimentos",
                10, true, AZUL, CREME, Element.ALIGN_LEFT);
        subtotal.setColspan(colunas - 1);
        t.addCell(subtotal);
        t.addCell(celula(moeda(total), 11, true, cor, CREME, Element.ALIGN_RIGHT));
        doc.add(t);
    }

    private static final class Decoracao extends PdfPageEventHelper {
        private PdfTemplate paginas;
        private int ultima;

        @Override public void onOpenDocument(PdfWriter writer, Document doc) {
            paginas = writer.getDirectContent().createTemplate(32, 14);
        }

        @Override public void onEndPage(PdfWriter writer, Document doc) {
            PdfContentByte tela = writer.getDirectContent();
            Rectangle folha = doc.getPageSize();
            tela.saveState();
            tela.setColorFill(AZUL);
            tela.rectangle(0, folha.getHeight() - 13, folha.getWidth(), 13);
            tela.fill();
            tela.setColorFill(AMARELO);
            tela.rectangle(0, folha.getHeight() - 17, folha.getWidth(), 4);
            tela.fill();
            tela.restoreState();
            ultima = writer.getPageNumber();
            ColumnText.showTextAligned(tela, Element.ALIGN_LEFT,
                    texto("Gerado pelo sistema Filomena 2.0", 9, false, CINZA), doc.left(), 28, 0);
            ColumnText.showTextAligned(tela, Element.ALIGN_RIGHT,
                    texto("Página " + ultima + " de", 9, false, CINZA), doc.right() - 23, 28, 0);
            tela.addTemplate(paginas, doc.right() - 20, 25);
        }

        @Override public void onCloseDocument(PdfWriter writer, Document doc) {
            ColumnText.showTextAligned(paginas, Element.ALIGN_LEFT,
                    texto(String.valueOf(ultima), 9, false, CINZA), 0, 3, 0);
        }
    }
}
