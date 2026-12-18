package com.mycompany.appfilomena.controller;

import com.mycompany.appfilomena.database.Estoque;
import com.mycompany.appfilomena.model.Produto;
import java.net.URL;
import java.math.BigDecimal;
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

    // Campos Gastos
    @FXML private TextField txtMotivoGasto, txtValorGasto;
    @FXML private VBox containerGastos;
    
    // Labels de Resumo
    @FXML private Label lblTotalProdutos, lblTotalRecebido, lblTotalGastos, lblLiquido;

    private BigDecimal totalGastosAcumulados = BigDecimal.ZERO;
    private List<GastoTemporario> listaGastos = new ArrayList<>();
    private DecimalFormat formatadorMoeda;

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        configurarFormatador();
        configurarAtualizacaoEmTempoReal();
        carregarItens();
    }

    @FXML private void adicionar() {
        if (FormularioProduto.abrir(null,false)) carregarItens();
    }

    private void carregarItens() {
        try {
            List<Produto> produtos=Estoque.produtos();
            var anteriores=new java.util.HashMap<Integer,String>();
            for (Linha linha:linhas) anteriores.put(linha.produto.getId(),linha.valor.getText());
            linhas.clear();
            itens.getChildren().clear();
            for (String categoria:Estoque.CATEGORIAS) {
                Label titulo=new Label(categoria);
                titulo.setStyle("-fx-text-fill:#10243b;-fx-font-weight:bold;-fx-padding:8 0 2 0;");
                itens.getChildren().add(titulo);
                for (Produto p:produtos) {
                    if (!categoria.equals(p.getCategoria())) continue;
                    Linha linha=new Linha(p);
                    linha.valor.setText(anteriores.getOrDefault(p.getId(),""));
                    linhas.add(linha);
                    Label nome=new Label(p.getNome());
                    nome.setStyle("-fx-text-fill:#334155;");
                    nome.setPrefWidth(320);
                    nome.setWrapText(true);
                    Label real=new Label("R$");
                    real.setStyle("-fx-text-fill:#334155;");
                    HBox bloco=new HBox(8,nome,real,linha.valor);
                    bloco.setAlignment(Pos.CENTER_LEFT);
                    itens.getChildren().add(bloco);
                }
            }
            recalcularAcerto();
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
            txtDinheiro, txtPix, txtMoeda, txtCheque, txtNotinha
        };

        for (TextField campo : camposMatematicos) {
            campo.textProperty().addListener((obs, old, novo) -> recalcularAcerto());
        }
    }

    private BigDecimal lerValor(TextField campo) {
        String texto=campo.getText().strip();
        if (texto.isEmpty()) return BigDecimal.ZERO;
        if (!texto.matches("(?:[0-9]+|[0-9]{1,3}(?:[.][0-9]{3})+)(?:,[0-9]{1,2})?"))
            throw new IllegalArgumentException("Informe um valor em reais. Use vírgula para centavos.");
        return new BigDecimal(texto.replace(".","").replace(',','.'));
    }

    private void recalcularAcerto() {
        try {
            BigDecimal recebido=lerValor(txtDinheiro).add(lerValor(txtPix)).add(lerValor(txtMoeda))
                    .add(lerValor(txtCheque)).add(lerValor(txtNotinha));
            lblTotalRecebido.setText("R$ " + formatadorMoeda.format(recebido));
            lblLiquido.setText("R$ " + formatadorMoeda.format(recebido.subtract(totalGastosAcumulados)));
        } catch (IllegalArgumentException ex) {
            lblTotalRecebido.setText("Revise os valores");
            lblLiquido.setText("—");
        }
        try {
            BigDecimal total=BigDecimal.ZERO;
            for (Linha linha:linhas) total=total.add(lerValor(linha.valor));
            lblTotalProdutos.setText("R$ " + formatadorMoeda.format(total));
        } catch (IllegalArgumentException ex) { lblTotalProdutos.setText("Revise os valores"); }
        lblTotalGastos.setText("R$ " + formatadorMoeda.format(totalGastosAcumulados));

    }

    @FXML
    private void adicionarGasto(ActionEvent event) {
        String motivo = txtMotivoGasto.getText().trim();
        BigDecimal valor;
        try { valor=lerValor(txtValorGasto); }
        catch (IllegalArgumentException ex) { TelaInicialController.erro(ex); return; }

        if (motivo.isEmpty() || valor.signum() <= 0) return;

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

        totalGastosAcumulados = totalGastosAcumulados.add(valor);
        recalcularAcerto(); 

        txtMotivoGasto.clear();
        txtValorGasto.clear();
        txtMotivoGasto.requestFocus();
    }

    private static class GastoTemporario {
        String motivo; BigDecimal valor;
        public GastoTemporario(String m, BigDecimal v) { this.motivo = m; this.valor = v; }
    }

    @FXML private VBox itens;
    private final List<Linha> linhas = new ArrayList<>();
    private final String operacao = java.util.UUID.randomUUID().toString();

    private class Linha {
        final Produto produto;
        final TextField valor = new TextField();

        Linha(Produto produto) {
            this.produto = produto;
            valor.setId("valor"+produto.getId());
            valor.setPromptText("0,00");
            valor.setPrefWidth(115);
            valor.setTooltip(new Tooltip(produto.getVenda()==0?"Configure o preço de venda em Estoque → Editar":
                    "R$ "+formatadorMoeda.format(BigDecimal.valueOf(produto.getVenda(),2))+" por "+produto.getUnidade()));
            valor.textProperty().addListener((obs, a, b) -> recalcularAcerto());
        }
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
            for (Linha linha:linhas) {
                long valor=lerValor(linha.valor).movePointRight(2).longValueExact();
                if (valor==0) continue;
                Produto p=linha.produto;
                long mil=Estoque.converter(valor,p.getVenda(),p.getUnidade(),p.getNome());
                venda.add(new Estoque.Item(p,mil,p.getVenda()));
            }
            if (venda.isEmpty()) throw new IllegalArgumentException("Informe o valor vendido por produto.");
            StringBuilder resumo = new StringBuilder();
            for (TextField campo : List.of(txtDinheiro, txtPix, txtMoeda, txtCheque, txtNotinha)) {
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
