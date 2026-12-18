package com.mycompany.appfilomena.controller;

import com.mycompany.appfilomena.database.Estoque;
import com.mycompany.appfilomena.model.Produto;
import java.net.URL;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

public class TelaVendasController implements Initializable {

    @FXML private VBox containerLinhasProdutos; 
    @FXML private Label lblTotalVenda;
    @FXML private Button btnFinalizar;

    private List<Produto> listaProdutos = new ArrayList<>();
    private Map<Integer, TextField> mapaCamposQuantidade = new HashMap<>();
    private Map<Integer, Label> mapaLabelsSubtotal = new HashMap<>(); 
    
    // Formatador para a Tela de Vendas
    private DecimalFormat formatadorMoeda;

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        configurarFormatador();
        carregarProdutosDoBanco();
        renderizarLinhasRomaneio();
    }
    
    private void configurarFormatador() {
        DecimalFormatSymbols simbolos = new DecimalFormatSymbols(new Locale("pt", "BR"));
        simbolos.setGroupingSeparator('.');
        simbolos.setDecimalSeparator(',');
        formatadorMoeda = new DecimalFormat("#,##0.00", simbolos);
    }

@FXML
    private void voltarParaMenu(ActionEvent event) {
        // Em vez de App.setRoot(), usamos o gerenciador da casca principal:
        TelaInicialController.carregarPagina("DashboardCards");
    }

    @FXML private void adicionar() {
        if (!FormularioProduto.abrir(null,false)) return;
        Map<Integer,String> valores = new HashMap<>();
        mapaCamposQuantidade.forEach((id,campo)->valores.put(id,campo.getText()));
        carregarProdutosDoBanco();
        renderizarLinhasRomaneio();
        mapaCamposQuantidade.forEach((id,campo)->campo.setText(valores.getOrDefault(id,"")));
    }

    private void carregarProdutosDoBanco() {
        try {
            listaProdutos = Estoque.produtos();
        } catch (Exception ex) { TelaInicialController.erro(ex); }
    }

    private void renderizarLinhasRomaneio() {
        containerLinhasProdutos.getChildren().clear();
        boolean alternarCor = false;

        for (Produto produto : listaProdutos) {
            HBox linha = new HBox();
            linha.setAlignment(Pos.CENTER_LEFT);
            linha.setPadding(new Insets(12, 30, 12, 30));
            
            if (alternarCor) {
                linha.setStyle("-fx-background-color: #f8fafc; -fx-border-color: #e2e8f0; -fx-border-width: 0 0 1 0;");
            } else {
                linha.setStyle("-fx-background-color: #ffffff; -fx-border-color: #e2e8f0; -fx-border-width: 0 0 1 0;");
            }
            alternarCor = !alternarCor;

            Label lblNome = new Label(produto.getNome().toUpperCase());
            lblNome.setPrefWidth(350);
            lblNome.setStyle("-fx-font-size: 14px; -fx-text-fill: #1e293b; -fx-font-family: 'Courier New'; -fx-font-weight: bold;");
            
            // Formatando o preço unitário do produto na tabela
            Label lblPrecoUnit = new Label("R$ " + formatadorMoeda.format(produto.getPreco()));
            lblPrecoUnit.setPrefWidth(150);
            lblPrecoUnit.setAlignment(Pos.CENTER);
            lblPrecoUnit.setStyle("-fx-font-size: 14px; -fx-text-fill: #475569;");

            TextField txtQtd = new TextField();
            txtQtd.setPromptText("0 " + produto.getUnidade());
            txtQtd.setPrefWidth(140);
            txtQtd.setAlignment(Pos.CENTER);
            txtQtd.setStyle("-fx-font-size: 14px; -fx-background-radius: 4; -fx-border-color: #cbd5e1; -fx-border-radius: 4;");

            HBox boxQtd = new HBox(txtQtd);
            boxQtd.setPrefWidth(180);
            boxQtd.setAlignment(Pos.CENTER);

            Label lblSubtotal = new Label("R$ 0,00");
            lblSubtotal.setPrefWidth(180);
            lblSubtotal.setAlignment(Pos.CENTER_RIGHT);
            lblSubtotal.setStyle("-fx-font-size: 15px; -fx-font-weight: bold; -fx-text-fill: #0f172a; -fx-font-family: 'Courier New';");

            txtQtd.textProperty().addListener((observable, oldValue, newValue) -> {
                atualizarValoresLinha();
            });

            mapaCamposQuantidade.put(produto.getId(), txtQtd);
            mapaLabelsSubtotal.put(produto.getId(), lblSubtotal);

            linha.getChildren().addAll(lblNome, lblPrecoUnit, boxQtd, lblSubtotal);
            containerLinhasProdutos.getChildren().add(linha);
        }
    }

    private final String operacao = java.util.UUID.randomUUID().toString();

    private List<Estoque.Item> calcular() {
        List<Estoque.Item> itens = new ArrayList<>();
        long total = 0;
        for (Produto p : listaProdutos) {
            String texto = mapaCamposQuantidade.get(p.getId()).getText();
            long mil = texto.isBlank() ? 0 : Estoque.numero(texto, 3);
            long preco = Math.round(p.getPreco() * 100);
            long valor = Estoque.subtotal(mil, preco);
            mapaLabelsSubtotal.get(p.getId()).setText("R$ " + formatadorMoeda.format(valor / 100.0));
            total = Math.addExact(total, valor);
            if (mil > 0) itens.add(new Estoque.Item(p, mil, preco));
        }
        lblTotalVenda.setText("R$ " + formatadorMoeda.format(total / 100.0));
        return itens;
    }

    private void atualizarValoresLinha() {
        try { calcular(); }
        catch (RuntimeException ex) { lblTotalVenda.setText("Revise as quantidades"); }
    }

    @FXML private void finalizarVenda(ActionEvent event) {
        try {
            List<Estoque.Item> itens = calcular();
            if (itens.isEmpty()) throw new IllegalArgumentException("Informe as quantidades compradas.");
            if (!TelaInicialController.confirmar("Registrar compra de " + lblTotalVenda.getText() + " e dar entrada no estoque?")) return;
            Estoque.registrar(operacao, null, itens, "");
            new Alert(Alert.AlertType.INFORMATION, "Compra registrada e estoque atualizado.").showAndWait();
            TelaInicialController.carregarPagina("TelaVendas");
        } catch (Exception ex) { TelaInicialController.erro(ex); }
    }
}
