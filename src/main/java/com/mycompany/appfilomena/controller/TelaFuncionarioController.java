package com.mycompany.appfilomena.controller;

import java.net.URL;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

public class TelaFuncionarioController implements Initializable {

    @FXML private TextField txtNomeVendedor;
    
    // Campos Recebimentos
    @FXML private TextField txtDinheiro, txtPix, txtMoeda, txtCheque, txtNotinha;
    // Campos Produtos
    @FXML private TextField txtManteiga, txtLeite, txtBebida, txtOutros;
    // Campos Gastos
    @FXML private TextField txtMotivoGasto, txtValorGasto;
    @FXML private VBox containerGastos;
    
    // Labels de Resumo
    @FXML private Label lblTotalProdutos, lblTotalRecebido, lblTotalGastos, lblLiquido;

    private double totalGastosAcumulados = 0.0;
    private List<GastoTemporario> listaGastos = new ArrayList<>();
    private DecimalFormat formatadorMoeda;

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        configurarFormatador();
        configurarAtualizacaoEmTempoReal();
    }

    private void configurarFormatador() {
        DecimalFormatSymbols simbolos = new DecimalFormatSymbols(new Locale("pt", "BR"));
        simbolos.setGroupingSeparator('.');
        simbolos.setDecimalSeparator(',');
        formatadorMoeda = new DecimalFormat("#,##0.00", simbolos);
    }

    private void configurarAtualizacaoEmTempoReal() {
        TextField[] camposMatematicos = {
            txtDinheiro, txtPix, txtMoeda, txtCheque, txtNotinha, 
            txtManteiga, txtLeite, txtBebida, txtOutros
        };

        for (TextField campo : camposMatematicos) {
            campo.textProperty().addListener((obs, old, novo) -> recalcularAcerto());
        }
    }

    private double lerValor(TextField campo) {
        String texto = campo.getText();
        if (texto == null || texto.trim().isEmpty()) return 0.0;
        try {
            return Double.parseDouble(texto.trim().replace(".", "").replace(",", "."));
        } catch (Exception e) { 
            return 0.0; 
        }
    }

    private void recalcularAcerto() {
        double recebido = lerValor(txtDinheiro) + lerValor(txtPix) + lerValor(txtMoeda) + lerValor(txtCheque) + lerValor(txtNotinha);
        double produtos = lerValor(txtManteiga) + lerValor(txtLeite) + lerValor(txtBebida) + lerValor(txtOutros);
        
        double liquido = recebido - totalGastosAcumulados;

        lblTotalRecebido.setText("R$ " + formatadorMoeda.format(recebido));
        lblTotalProdutos.setText("R$ " + formatadorMoeda.format(produtos));
        lblTotalGastos.setText("R$ " + formatadorMoeda.format(totalGastosAcumulados));
        lblLiquido.setText("R$ " + formatadorMoeda.format(liquido));
    }

    @FXML
    private void adicionarGasto(ActionEvent event) {
        String motivo = txtMotivoGasto.getText().trim();
        double valor = lerValor(txtValorGasto);

        if (motivo.isEmpty() || valor <= 0) return;

        listaGastos.add(new GastoTemporario(motivo, valor));

        HBox linha = new HBox();
        linha.setAlignment(Pos.CENTER_LEFT);
        linha.setStyle("-fx-border-color: #cbd5e1; -fx-border-width: 0 0 1 0; -fx-padding: 8 0;");

        Label lblMotivo = new Label(motivo.toUpperCase());
        // CORREÇÃO: Forçando a cor do motivo para escuro para não sumir no fundo claro!
        lblMotivo.setStyle("-fx-text-fill: #0f172a; -fx-font-weight: bold;");

        Region espaco = new Region();
        HBox.setHgrow(espaco, javafx.scene.layout.Priority.ALWAYS);
        
        Label lblVal = new Label("R$ " + formatadorMoeda.format(valor));
        lblVal.setStyle("-fx-text-fill: #ef4444; -fx-font-weight: bold;");

        linha.getChildren().addAll(lblMotivo, espaco, lblVal);
        containerGastos.getChildren().add(linha);

        totalGastosAcumulados += valor;
        recalcularAcerto(); 

        txtMotivoGasto.clear();
        txtValorGasto.clear();
        txtMotivoGasto.requestFocus();
    }

    private static class GastoTemporario {
        String motivo; double valor;
        public GastoTemporario(String m, double v) { this.motivo = m; this.valor = v; }
    }
}