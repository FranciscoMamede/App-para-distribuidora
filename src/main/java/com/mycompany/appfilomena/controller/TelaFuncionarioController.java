package com.mycompany.appfilomena.controller;

import com.mycompany.appfilomena.database.Estoque;
import com.mycompany.appfilomena.model.Produto;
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
        try {
            for (Produto p : Estoque.produtos()) {
                Linha linha = new Linha(p);
                linhas.add(linha);
                Label nome = new Label(p.getNome() + " • " + Estoque.quantidade(p.getSaldo()) + " " + p.getUnidade());
                nome.setPrefWidth(265);
                nome.setStyle("-fx-text-fill:#10243b;");
                nome.setWrapText(true);
                itens.getChildren().add(new HBox(10, nome, linha.quantidade, linha.preco));
            }
        } catch (Exception ex) { TelaInicialController.erro(ex); }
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
        try {
            long total = calcularItens(new ArrayList<>());
            lblTotalProdutos.setText("R$ " + formatadorMoeda.format(total > 0 ? total / 100.0 : produtos));
        } catch (RuntimeException ex) { lblTotalProdutos.setText("Revise os itens"); }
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

    @FXML private VBox itens;
    private final List<Linha> linhas = new ArrayList<>();
    private final String operacao = java.util.UUID.randomUUID().toString();

    private class Linha {
        final Produto produto;
        final TextField quantidade = new TextField();
        final TextField preco = new TextField();

        Linha(Produto produto) {
            this.produto = produto;
            quantidade.setPromptText("Qtd.");
            preco.setPromptText("R$ unitário");
            for (TextField campo : List.of(quantidade, preco)) {
                campo.setPrefWidth(105);
                campo.textProperty().addListener((obs, a, b) -> recalcularAcerto());
            }
        }
    }

    private long calcularItens(List<Estoque.Item> venda) {
        long total = 0;
        for (Linha linha : linhas) {
            if (linha.quantidade.getText().isBlank() && linha.preco.getText().isBlank()) continue;
            long q = Estoque.numero(linha.quantidade.getText(), 3);
            long preco = Estoque.numero(linha.preco.getText(), 2);
            long valor = Estoque.subtotal(q, preco);
            if (valor <= 0) throw new IllegalArgumentException("Informe quantidade e preço de venda para " + linha.produto.getNome());
            venda.add(new Estoque.Item(linha.produto, q, preco));
            total = Math.addExact(total, valor);
        }
        return total;
    }

    @FXML private void cadastrar() {
        try {
            Estoque.cadastrar(txtNomeVendedor.getText());
            new Alert(Alert.AlertType.INFORMATION, "Funcionário cadastrado.").showAndWait();
        } catch (Exception ex) { TelaInicialController.erro(ex); }
    }

    @FXML private void finalizar() {
        try {
            String nome = txtNomeVendedor.getText().strip();
            if (nome.isBlank()) throw new IllegalArgumentException("Informe o funcionário.");
            List<Estoque.Item> venda = new ArrayList<>();
            long total = calcularItens(venda);
            if (venda.isEmpty()) throw new IllegalArgumentException("Informe os itens vendidos, com quantidade e preço.");
            double categorias = lerValor(txtManteiga) + lerValor(txtLeite) + lerValor(txtBebida) + lerValor(txtOutros);
            if (categorias != 0 && Math.round(categorias * 100) != total)
                throw new IllegalArgumentException("A soma das categorias difere do valor dos produtos vendidos.");
            StringBuilder resumo = new StringBuilder();
            for (TextField campo : List.of(txtDinheiro, txtPix, txtMoeda, txtCheque, txtNotinha,
                    txtManteiga, txtLeite, txtBebida, txtOutros)) {
                if (!campo.getText().isBlank()) {
                    if (!campo.getText().trim().matches("(?:[0-9]+|[0-9]{1,3}(?:[.][0-9]{3})+)(?:,[0-9]{1,2})?"))
                        throw new IllegalArgumentException("Confira os valores em reais. Use vírgula para centavos.");
                    resumo.append(campo.getId().substring(3)).append(": ").append(campo.getText()).append("  ");
                }
            }
            for (GastoTemporario gasto : listaGastos)
                resumo.append("\nGasto: ").append(gasto.motivo).append(" R$ ").append(formatadorMoeda.format(gasto.valor));
            if (!TelaInicialController.confirmar("Registrar venda de " + lblTotalProdutos.getText() + " para " + nome + " e baixar o estoque?")) return;
            Estoque.registrar(operacao, nome, venda, resumo.toString());
            new Alert(Alert.AlertType.INFORMATION, "Acerto registrado e estoque atualizado.").showAndWait();
            TelaInicialController.carregarPagina("TelaFuncionario");
        } catch (Exception ex) { TelaInicialController.erro(ex); }
    }
}
