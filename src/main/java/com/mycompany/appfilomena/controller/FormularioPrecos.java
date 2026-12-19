package com.mycompany.appfilomena.controller;

import com.mycompany.appfilomena.database.Estoque;
import com.mycompany.appfilomena.model.Produto;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import javafx.event.ActionEvent;
import javafx.scene.control.*;
import javafx.scene.layout.*;

final class FormularioPrecos {
    private FormularioPrecos() {}

    private static final class Linha {
        final Produto produto;
        final TextField custo, venda;

        Linha(Produto produto) {
            this.produto = produto;
            custo = new TextField(BigDecimal.valueOf(produto.getPreco()).setScale(2, RoundingMode.HALF_UP)
                    .toPlainString().replace('.', ','));
            venda = new TextField(produto.getVenda() == 0 ? "" :
                    BigDecimal.valueOf(produto.getVenda(), 2).toPlainString().replace('.', ','));
            venda.setPromptText("Sem preço");
        }

        long ler(TextField campo) {
            campo.getStyleClass().remove("invalido");
            try {
                if (campo == venda && campo.getText().isBlank()) return 0;
                return Estoque.numero(campo.getText(), 2);
            } catch (IllegalArgumentException ex) {
                campo.getStyleClass().add("invalido");
                campo.requestFocus();
                throw new IllegalArgumentException(produto.getNome() + " — "
                        + (campo == custo ? "Custo de compra" : "Preço de venda") + ". " + ex.getMessage(), ex);
            }
        }
    }

    static boolean abrir() {
        List<Produto> produtos;
        try {
            produtos = Estoque.produtos();
        } catch (SQLException ex) {
            TelaInicialController.erro(ex);
            return false;
        }
        Dialog<ButtonType> dialogo = new Dialog<>();
        dialogo.setTitle("Alterar preços");
        DialogPane painel = dialogo.getDialogPane();
        painel.getStylesheets().add(FormularioPrecos.class.getResource("/com/mycompany/appfilomena/painel.css").toExternalForm());
        painel.getStyleClass().addAll("aba", "pagina");
        GridPane grade = new GridPane();
        grade.getStyleClass().addAll("bloco", "precos");
        grade.getColumnConstraints().addAll(new ColumnConstraints(320), new ColumnConstraints(158), new ColumnConstraints(158));
        grade.addRow(0, new Label("Produto"), new Label("Custo compra (R$)"), new Label("Preço venda (R$)"));
        List<Linha> linhas = new ArrayList<>();
        for (Produto p : produtos) {
            Linha linha = new Linha(p);
            linhas.add(linha);
            Label nome = new Label(p.getNome() + " • " + p.getUnidade());
            nome.setWrapText(true);
            grade.addRow(linhas.size(), nome, linha.custo, linha.venda);
        }
        ScrollPane rolagem = new ScrollPane(grade);
        rolagem.setFitToWidth(true);
        rolagem.setPrefViewportWidth(730);
        rolagem.setPrefViewportHeight(Math.min(435, 68 + 50 * linhas.size()));
        Label titulo = new Label("Alterar preços");
        titulo.getStyleClass().add("cabecalho");
        painel.setContent(new VBox(10, titulo, new Label("Deixe a venda em branco para manter o produto sem preço de venda."), rolagem));
        ButtonType salvar = new ButtonType("Salvar", ButtonBar.ButtonData.OK_DONE);
        painel.getButtonTypes().addAll(salvar, new ButtonType("Cancelar", ButtonBar.ButtonData.CANCEL_CLOSE));
        var botao = painel.lookupButton(salvar);
        botao.getStyleClass().add("primario");
        botao.addEventFilter(ActionEvent.ACTION, evento -> {
            try {
                List<Estoque.AlteracaoPreco> alteracoes = new ArrayList<>();
                for (Linha linha : linhas) {
                    alteracoes.add(new Estoque.AlteracaoPreco(linha.produto.getId(),
                            linha.ler(linha.custo), linha.ler(linha.venda)));
                }
                Estoque.atualizarPrecos(alteracoes);
            } catch (SQLException | IllegalArgumentException ex) {
                evento.consume();
                TelaInicialController.erro(ex);
            }
        });
        return dialogo.showAndWait().orElse(null) == salvar;
    }
}
