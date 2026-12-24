package com.mycompany.appfilomena.controller;

import com.mycompany.appfilomena.database.Estoque;
import com.mycompany.appfilomena.model.Produto;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.scene.control.*;
import javafx.scene.layout.*;

final class FormularioEstoqueReal {
    private FormularioEstoqueReal() {}

    private static final class Linha {
        final Produto produto;
        final TextField real;
        final Label diferenca = new Label();

        Linha(Produto produto) {
            this.produto = produto;
            real = new TextField(Estoque.quantidade(produto.getEstoqueRealMil()));
            real.textProperty().addListener((obs, antigo, atual) -> atualizar());
            atualizar();
        }

        void atualizar() {
            diferenca.getStyleClass().removeAll("positivo", "negativo", "sobra");
            real.getStyleClass().remove("invalido");
            try {
                long mil = Estoque.quantidadeInteira(real.getText()) - produto.getSaldo();
                diferenca.setText(Estoque.quantidade(mil));
                diferenca.getStyleClass().add(ResumoFuncionariosController.cor(mil));
            } catch (IllegalArgumentException ex) {
                real.getStyleClass().add("invalido");
                diferenca.setText("—");
            }
        }

        Estoque.AlteracaoEstoqueReal ler() {
            try {
                return new Estoque.AlteracaoEstoqueReal(produto.getId(), Estoque.quantidadeInteira(real.getText()));
            } catch (IllegalArgumentException ex) {
                real.requestFocus();
                real.selectAll();
                throw new IllegalArgumentException(produto.getNome() + " — informe um inteiro positivo ou zero, sem vírgula.", ex);
            }
        }
    }

    static boolean abrir(Produto selecionado) {
        List<Produto> produtos;
        try {
            produtos = Estoque.produtos();
        } catch (SQLException ex) {
            TelaInicialController.erro(ex);
            return false;
        }
        Dialog<ButtonType> dialogo = new Dialog<>();
        dialogo.setTitle("Alterar estoque real");
        DialogPane painel = dialogo.getDialogPane();
        painel.getStylesheets().add(FormularioEstoqueReal.class.getResource("/com/mycompany/appfilomena/painel.css").toExternalForm());
        painel.getStyleClass().addAll("aba", "pagina", "contagem");
        GridPane grade = new GridPane();
        grade.getStyleClass().addAll("bloco", "precos");
        for (int largura : new int[]{280, 145, 125, 100})
            grade.getColumnConstraints().add(new ColumnConstraints(largura));
        grade.addRow(0, new Label("Produto"), new Label("Estoque esperado"), new Label("Estoque real"), new Label("Diferença"));
        List<Linha> linhas = new ArrayList<>();
        ScrollPane rolagem = new ScrollPane(grade);
        for (Produto p : produtos) {
            Linha linha = new Linha(p);
            linhas.add(linha);
            Label nome = new Label(p.getNome() + " • " + p.getUnidade());
            nome.setWrapText(true);
            HBox esperado = HistoricoAcertosController.quantidade(Estoque.quantidade(p.getSaldo()), p.isEstoqueArredondado());
            grade.addRow(linhas.size(), nome, esperado, linha.real, linha.diferenca);
            if (selecionado != null && selecionado.getId() == p.getId()) {
                dialogo.setOnShown(e -> Platform.runLater(() -> {
                    linha.real.requestFocus();
                    linha.real.selectAll();
                    double excesso = grade.getHeight() - rolagem.getViewportBounds().getHeight();
                    if (excesso > 0) rolagem.setVvalue(Math.min(1, linha.real.getLayoutY() / excesso));
                }));
            }
        }
        rolagem.setFitToWidth(true);
        rolagem.setPrefViewportWidth(755);
        rolagem.setPrefViewportHeight(Math.min(435, 68 + 50 * linhas.size()));
        Label titulo = new Label("Alterar estoque real");
        titulo.getStyleClass().add("cabecalho");
        painel.setContent(new VBox(10, titulo, new Label("Informe a contagem física em números inteiros. O estoque esperado será mantido."), rolagem));
        ButtonType salvar = new ButtonType("Salvar", ButtonBar.ButtonData.OK_DONE);
        painel.getButtonTypes().addAll(salvar, new ButtonType("Cancelar", ButtonBar.ButtonData.CANCEL_CLOSE));
        var botao = painel.lookupButton(salvar);
        botao.getStyleClass().add("primario");
        botao.addEventFilter(ActionEvent.ACTION, evento -> {
            try {
                List<Estoque.AlteracaoEstoqueReal> alteracoes = new ArrayList<>();
                for (Linha linha : linhas) alteracoes.add(linha.ler());
                Estoque.atualizarEstoqueReal(alteracoes);
            } catch (SQLException | IllegalArgumentException ex) {
                evento.consume();
                TelaInicialController.erro(ex);
            }
        });
        return dialogo.showAndWait().orElse(null) == salvar;
    }
}
