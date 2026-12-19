package com.mycompany.appfilomena.controller;

import com.mycompany.appfilomena.database.GerenciadorBanco;
import com.mycompany.appfilomena.util.RelatorioBoletosPdf;
import com.mycompany.appfilomena.util.RelatorioBoletosPdf.DadosFechamentoPdf;
import com.mycompany.appfilomena.util.RelatorioBoletosPdf.Lancamento;
import static com.mycompany.appfilomena.util.RelatorioBoletosPdf.moeda;
import java.awt.Desktop;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;

public final class TelaHistoricoBoletosController {
    @FXML private ListView<ResumoFechamento> listViewFechamentos;
    @FXML private VBox painel, containerDetalhes, containerCreditos;
    @FXML private ScrollPane rolagem;
    @FXML private Label titulo, mensagem, tituloCreditos, tituloItens;
    @FXML private Label lblResumoRelacao, lblResumoCreditos, lblResumoGeral;
    @FXML private Button baixar;

    private static final class ResumoFechamento {
        final long id, totalGeral;
        final String data, hora;

        ResumoFechamento(ResultSet r) throws SQLException {
            id = r.getLong("id");
            data = r.getString("data");
            hora = r.getString("hora");
            totalGeral = centavos(r, "total_geral");
        }
    }

    private static Region espaco() {
        Region r = new Region();
        HBox.setHgrow(r, Priority.ALWAYS);
        return r;
    }

    private static final class CelulaFechamento extends ListCell<ResumoFechamento> {
        private final Label data = new Label(), codigo = new Label(), valor = new Label();
        private final HBox linha = new HBox(6, new VBox(4, data, codigo), espaco(), valor);

        CelulaFechamento() {
            codigo.getStyleClass().add("identificador");
            valor.getStyleClass().add("forte");
            linha.getStyleClass().add("fechamento");
            linha.prefWidthProperty().bind(widthProperty().subtract(6));
        }

        @Override protected void updateItem(ResumoFechamento item, boolean vazio) {
            super.updateItem(item, vazio);
            if (vazio || item == null) {
                setGraphic(null);
                return;
            }
            data.setText(item.data);
            codigo.setText("#" + item.id + (item.hora == null || item.hora.isBlank() ? "" : " • " + item.hora));
            valor.setText(moeda(item.totalGeral));
            setGraphic(linha);
        }
    }

    @FXML private void initialize() {
        painel.managedProperty().bind(painel.visibleProperty());
        mensagem.visibleProperty().bind(painel.visibleProperty().not());
        mensagem.managedProperty().bind(mensagem.visibleProperty());
        baixar.disableProperty().bind(painel.visibleProperty().not());
        listViewFechamentos.setCellFactory(lista -> new CelulaFechamento());
        listViewFechamentos.getSelectionModel().selectedItemProperty().addListener((obs, anterior, novo) -> mostrar(novo));
        mostrar(null);
        try (Connection c = GerenciadorBanco.conectar(); Statement s = c.createStatement();
             ResultSet r = s.executeQuery("SELECT id,data,hora,total_geral FROM fechamentos_boletos ORDER BY id DESC")) {
            while (r.next()) listViewFechamentos.getItems().add(new ResumoFechamento(r));
        } catch (SQLException | ArithmeticException ex) {
            mensagem.setText("Não foi possível carregar o histórico.");
            TelaInicialController.erro(ex);
        }
    }

    private static long centavos(ResultSet r, String coluna) throws SQLException {
        BigDecimal valor = r.getBigDecimal(coluna);
        return valor == null ? 0 : valor.setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact();
    }

    private static DadosFechamentoPdf consultar(long id) throws SQLException {
        String sql = "SELECT f.*, i.estabelecimento, i.valor FROM fechamentos_boletos f "
                + "LEFT JOIN itens_fechamento_boletos i ON i.fechamento_id=f.id WHERE f.id=? ORDER BY i.id";
        try (Connection c = GerenciadorBanco.conectar(); PreparedStatement p = c.prepareStatement(sql)) {
            p.setLong(1, id);
            try (ResultSet r = p.executeQuery()) {
                if (!r.next()) throw new SQLException("Fechamento não encontrado. Reabra o histórico.");
                String data = r.getString("data");
                String hora = r.getString("hora");
                long relacao = centavos(r, "total_relacao");
                long totalCreditos = centavos(r, "total_creditos");
                long geral = centavos(r, "total_geral");
                List<Lancamento> creditos = List.of(
                        new Lancamento("DEPÓSITO", centavos(r, "deposito")),
                        new Lancamento("PIX", centavos(r, "pix")),
                        new Lancamento("CHEQUE", centavos(r, "cheque")),
                        new Lancamento("BOLETOS DE CRÉDITO", centavos(r, "boletos_credito")));
                List<Lancamento> itens = new ArrayList<>();
                do {
                    String nome = r.getString("estabelecimento");
                    if (nome != null) itens.add(new Lancamento(nome, centavos(r, "valor")));
                } while (r.next());
                return new DadosFechamentoPdf(id, data, hora, relacao, totalCreditos, geral, creditos, itens);
            }
        }
    }

    private void mostrar(ResumoFechamento resumo) {
        painel.setVisible(false);
        titulo.setText("Detalhes do fechamento");
        mensagem.setText("Selecione um fechamento na lista ao lado para visualizar os detalhes.");
        if (resumo == null) return;
        try {
            DadosFechamentoPdf d = consultar(resumo.id);
            titulo.setText("Fechamento #" + d.id + " • " + d.dataComHora());
            lblResumoRelacao.setText(moeda(d.totalEstabelecimentos));
            lblResumoCreditos.setText(moeda(d.totalCreditos));
            lblResumoGeral.setText(moeda(d.somaGeral));
            tituloCreditos.setText("Detalhamento de créditos (" + d.creditos.size() + ")");
            tituloItens.setText("Estabelecimentos vinculados (" + d.estabelecimentos.size() + ")");
            preencher(containerCreditos, d.creditos, true);
            preencher(containerDetalhes, d.estabelecimentos, false);
            rolagem.setVvalue(0);
            painel.setVisible(true);
        } catch (SQLException | ArithmeticException ex) {
            mensagem.setText("Não foi possível carregar este fechamento.");
            TelaInicialController.erro(ex);
        }
    }

    private void preencher(VBox caixa, List<Lancamento> itens, boolean credito) {
        caixa.getChildren().clear();
        if (itens.isEmpty()) {
            Label aviso = new Label(credito ? "Nenhum crédito lançado neste fechamento." : "Nenhum estabelecimento registrado.");
            aviso.getStyleClass().add("vazio");
            caixa.getChildren().add(aviso);
        }
        for (Lancamento item : itens) {
            Label nome = new Label(item.nome);
            nome.setWrapText(true);
            Label valor = new Label(moeda(item.valor));
            valor.setMinWidth(Region.USE_PREF_SIZE);
            valor.getStyleClass().add(credito ? "positivo" : "forte");
            HBox linha = new HBox(nome, espaco(), valor);
            linha.getStyleClass().add("linha-financeira");
            if (caixa.getChildren().size() % 2 == 0) linha.getStyleClass().add("alternada");
            caixa.getChildren().add(linha);
        }
    }

    @FXML private void baixarPdf() {
        ResumoFechamento resumo = listViewFechamentos.getSelectionModel().getSelectedItem();
        if (resumo == null) return;
        FileChooser escolha = new FileChooser();
        escolha.setTitle("Salvar relatório de boletos");
        escolha.getExtensionFilters().add(new FileChooser.ExtensionFilter("Documento PDF", "*.pdf"));
        escolha.setInitialFileName("relatorio-boletos-" + resumo.data.replaceAll("[^0-9]+", "-")
                + "-id" + resumo.id + ".pdf");
        File destino = escolha.showSaveDialog(baixar.getScene().getWindow());
        if (destino == null) return;
        try {
            RelatorioBoletosPdf.gerar(consultar(resumo.id), destino.toPath());
        } catch (SQLException | IOException | RuntimeException ex) {
            TelaInicialController.erro(new IOException("Não foi possível gerar o PDF. " + ex.getMessage(), ex));
            return;
        }
        Alert aviso = new Alert(Alert.AlertType.INFORMATION, destino.getAbsolutePath(), ButtonType.OK);
        aviso.setHeaderText("Relatório salvo com sucesso");
        ButtonType abrir = new ButtonType("Abrir PDF");
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN))
            aviso.getButtonTypes().add(abrir);
        if (aviso.showAndWait().orElse(ButtonType.OK) == abrir) {
            try {
                Desktop.getDesktop().open(destino);
            } catch (IOException | RuntimeException ex) {
                TelaInicialController.erro(new IOException("PDF salvo, mas não foi possível abri-lo. " + ex.getMessage(), ex));
            }
        }
    }
}
