package com.mycompany.appfilomena.controller;

import com.mycompany.appfilomena.database.GerenciadorBanco;
import com.mycompany.appfilomena.model.Produto;
import java.net.URL;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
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
    private double totalGeralVenda = 0.0;
    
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

    private void carregarProdutosDoBanco() {
        listaProdutos.clear();
        String sql = "SELECT * FROM produtos";
        try (Connection conn = GerenciadorBanco.conectar();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {

            while (rs.next()) {
                Produto prod = new Produto(
                    rs.getInt("id"),
                    rs.getString("nome"),
                    rs.getDouble("preco"),
                    rs.getInt("eh_por_peso") == 1
                );
                listaProdutos.add(prod);
            }
        } catch (Exception e) {
            System.out.println("Erro ao carregar produtos: " + e.getMessage());
        }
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
            txtQtd.setPromptText(produto.isEhPorPeso() ? "0,000 KG" : "0 UN");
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
                atualizarValoresLinha(produto, txtQtd, lblSubtotal);
            });

            mapaCamposQuantidade.put(produto.getId(), txtQtd);
            mapaLabelsSubtotal.put(produto.getId(), lblSubtotal);

            linha.getChildren().addAll(lblNome, lblPrecoUnit, boxQtd, lblSubtotal);
            containerLinhasProdutos.getChildren().add(linha);
        }
    }

    private void atualizarValoresLinha(Produto produto, TextField txtQtd, Label lblSubtotal) {
        double subtotal = 0.0;
        String texto = txtQtd.getText().trim();
        
        if (!texto.isEmpty()) {
            try {
                double qtd = Double.parseDouble(texto.replace(",", "."));
                subtotal = qtd * produto.getPreco();
                // Formatando o subtotal da linha em tempo real
                lblSubtotal.setText("R$ " + formatadorMoeda.format(subtotal));
            } catch (NumberFormatException e) {
                lblSubtotal.setText("R$ 0,00");
            }
        } else {
            lblSubtotal.setText("R$ 0,00");
        }
        recalcularTotalGeral();
    }

    private void recalcularTotalGeral() {
        totalGeralVenda = 0.0;
        for (Produto produto : listaProdutos) {
            TextField txtQtd = mapaCamposQuantidade.get(produto.getId());
            if (txtQtd != null && !txtQtd.getText().trim().isEmpty()) {
                try {
                    double qtd = Double.parseDouble(txtQtd.getText().trim().replace(",", "."));
                    totalGeralVenda += qtd * produto.getPreco();
                } catch (NumberFormatException e) {
                }
            }
        }
        // Formatando o total geral da venda na barra inferior
        lblTotalVenda.setText("R$ " + formatadorMoeda.format(totalGeralVenda));
    }

    @FXML
    private void finalizarVenda(ActionEvent event) {
        if (totalGeralVenda == 0) {
            Alert alerta = new Alert(Alert.AlertType.WARNING);
            alerta.setTitle("Aviso");
            alerta.setHeaderText(null);
            alerta.setContentText("O romaneio está vazio! Insira quantidades para finalizar.");
            alerta.showAndWait();
            return;
        }

        Alert alertaSucesso = new Alert(Alert.AlertType.INFORMATION);
        alertaSucesso.setTitle("Romaneio Emitido");
        alertaSucesso.setHeaderText(null);
        // Formatando o valor que aparece na caixinha de aviso de sucesso
        alertaSucesso.setContentText(String.format("Romaneio gerado com sucesso offline!\nTotal Geral: R$ " + formatadorMoeda.format(totalGeralVenda)));
        alertaSucesso.showAndWait();

        for (TextField txt : mapaCamposQuantidade.values()) {
            txt.clear();
        }
        for (Label lbl : mapaLabelsSubtotal.values()) {
            lbl.setText("R$ 0,00");
        }
        lblTotalVenda.setText("R$ 0,00");
    }
}