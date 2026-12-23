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
    @FXML private Label lblTotalProdutos, lblTotalRecebido, lblTotalGastos, lblLiquido, lblDiferenca;
    @FXML private Tab abaResumo;
    @FXML private ResumoFuncionariosController resumoController;
    private final List<String> nomes = new ArrayList<>();

    private BigDecimal totalGastosAcumulados = BigDecimal.ZERO;
    private List<GastoTemporario> listaGastos = new ArrayList<>();
    private DecimalFormat formatadorMoeda;

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        resumoController.aoExcluir(nome -> {
            nomes.remove(nome);
            if (nome.equalsIgnoreCase(txtNomeVendedor.getText().strip())) txtNomeVendedor.clear();
        });
        abaResumo.setOnSelectionChanged(event -> {
            if (abaResumo.isSelected()) resumoController.atualizar();
        });
        configurarFormatador();
        configurarAtualizacaoEmTempoReal();
        Autocomplete.configurar(txtNomeVendedor, nomes);
        try { atualizarNomes(); }
        catch (java.sql.SQLException ex) { TelaInicialController.erro(ex); }
        carregarItens();
    }

    @FXML private void adicionar() {
        if (FormularioProduto.abrir(null,false)) carregarItens();
    }

    @FXML private void alterarPrecos() {
        if (FormularioPrecos.abrir()) carregarItens();
    }

    private void carregarItens() {
        try {
            List<Produto> produtos=Estoque.produtos();
            var anteriores=new java.util.HashMap<Integer,String>();
            for (Linha linha:linhas) anteriores.put(linha.produto.getId(),linha.valor.getText());
            linhas.clear();
            itens.getChildren().clear();
            for (Produto p : produtos) {
                Linha linha=new Linha(p);
                linha.valor.setText(anteriores.getOrDefault(p.getId(),""));
                linhas.add(linha);
                Label nome=new Label(p.getNome());
                nome.getStyleClass().add("descricao");
                nome.setPrefWidth(320);
                nome.setWrapText(true);
                Label real=new Label("R$");
                real.getStyleClass().add("descricao");
                VBox descricao = new VBox(2, nome);
                if (p.getUnidadesPorPreco() > 1) descricao.getChildren().add(linha.detalhe);
                HBox bloco=new HBox(8,descricao,real,linha.valor);
                bloco.setAlignment(Pos.CENTER_LEFT);
                itens.getChildren().add(bloco);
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
        String texto = campo.getText();
        if (texto == null || texto.isBlank()) return BigDecimal.ZERO;
        return BigDecimal.valueOf(Estoque.numero(texto, 2), 2);
    }

    private long centavos(TextField campo) {
        return lerValor(campo).movePointRight(2).longValueExact();
    }

    private void recalcularAcerto() {
        BigDecimal liquido = null;
        lblLiquido.getStyleClass().removeAll("positivo", "negativo");
        lblDiferenca.setText("—");
        lblDiferenca.getStyleClass().removeAll("positivo", "negativo", "sobra");
        try {
            BigDecimal recebido=lerValor(txtDinheiro).add(lerValor(txtPix)).add(lerValor(txtMoeda))
                    .add(lerValor(txtCheque)).add(lerValor(txtNotinha));
            lblTotalRecebido.setText("R$ " + formatadorMoeda.format(recebido));
            liquido = recebido.subtract(totalGastosAcumulados);
            lblLiquido.getStyleClass().add(liquido.signum() < 0 ? "negativo" : "positivo");
            lblLiquido.setText("R$ " + formatadorMoeda.format(liquido));
        } catch (IllegalArgumentException ex) {
            lblTotalRecebido.setText("Revise os valores");
            lblLiquido.setText("—");
        }
        try {
            BigDecimal total=BigDecimal.ZERO;
            for (Linha linha:linhas) total=total.add(lerValor(linha.valor));
            lblTotalProdutos.setText("R$ " + formatadorMoeda.format(total));
            if (liquido != null) {
                BigDecimal diferenca = liquido.subtract(total);
                lblDiferenca.setText("R$ " + formatadorMoeda.format(diferenca));
                int sinal = diferenca.signum();
                lblDiferenca.getStyleClass().add(sinal == 0 ? "positivo" : sinal < 0 ? "negativo" : "sobra");
            }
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

        GastoTemporario gasto = new GastoTemporario(motivo, valor);
        listaGastos.add(gasto);

        HBox linha = new HBox();
        linha.setAlignment(Pos.CENTER_LEFT);
        linha.getStyleClass().add("linha-financeira");

        Label lblMotivo = new Label(motivo.toUpperCase());
        lblMotivo.getStyleClass().add("forte");

        Region espaco = new Region();
        HBox.setHgrow(espaco, javafx.scene.layout.Priority.ALWAYS);
        
        Label lblVal = new Label("R$ " + formatadorMoeda.format(valor));
        lblVal.getStyleClass().add("negativo");

        Button remover = new Button("Remover");
        remover.setOnAction(e -> {
            listaGastos.remove(gasto);
            containerGastos.getChildren().remove(linha);
            atualizarGastos();
        });
        lblMotivo.setWrapText(true);
        lblMotivo.setMaxWidth(245);
        linha.getChildren().addAll(lblMotivo, espaco, lblVal, remover);
        containerGastos.getChildren().add(linha);

        atualizarGastos();

        txtMotivoGasto.clear();
        txtValorGasto.clear();
        txtMotivoGasto.requestFocus();
    }

    private void atualizarGastos() {
        totalGastosAcumulados = listaGastos.stream().map(g -> g.valor).reduce(BigDecimal.ZERO, BigDecimal::add);
        recalcularAcerto();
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
        final Label detalhe = new Label();

        long quantidade(long total) {
            produto.validarPrecoVenda(produto.getVenda());
            return Estoque.converter(total, produto.getVenda(), produto.getUnidade(),
                    produto.getNome(), produto.getUnidadesPorPreco());
        }

        String potes(long mil) {
            return Estoque.quantidade(mil) + (mil == 1000 ? " pote" : " potes");
        }

        void atualizarDetalhe() {
            if (produto.getUnidadesPorPreco() == 1) return;
            String texto = valor.getTooltip().getText();
            try {
                long total = centavos(valor);
                if (total > 0) texto += " → " + potes(quantidade(total));
            } catch (IllegalArgumentException ex) {
                texto += " • Revise o valor";
            }
            detalhe.setText(texto);
        }

        Linha(Produto produto) {
            this.produto = produto;
            valor.setId("valor"+produto.getId());
            valor.setPromptText("0,00");
            valor.setPrefWidth(115);
            String preco = "R$ " + formatadorMoeda.format(BigDecimal.valueOf(produto.getVenda(), 2));
            String unitario = "R$ " + formatadorMoeda.format(BigDecimal.valueOf(produto.precoVendaUnitarioCentavos(), 2));
            valor.setTooltip(new Tooltip(produto.getVenda() == 0 ? "Configure o preço de venda em Alterar preços" :
                    produto.getUnidadesPorPreco() > 1 ? preco + "/kg • " + unitario + "/pote" :
                    preco + " por " + produto.getUnidade()));
            detalhe.getStyleClass().add("preco-pote");
            detalhe.setWrapText(true);
            atualizarDetalhe();
            valor.textProperty().addListener((obs, a, b) -> {
                atualizarDetalhe();
                recalcularAcerto();
            });
        }
    }

    private void atualizarNomes() throws java.sql.SQLException {
        List<String> atualizados = Estoque.funcionarios();
        nomes.clear();
        nomes.addAll(atualizados);
    }

    @FXML private void cadastrar() {
        try {
            Estoque.cadastrar(txtNomeVendedor.getText());
            atualizarNomes();
            new Alert(Alert.AlertType.INFORMATION, "Funcionário cadastrado.").showAndWait();
        } catch (Exception ex) { TelaInicialController.erro(ex); }
    }

    @FXML private void finalizar() {
        try {
            String nome = txtNomeVendedor.getText().strip();
            if (nome.isBlank()) throw new IllegalArgumentException("Informe o funcionário.");
            List<Estoque.Item> venda = new ArrayList<>();
            StringBuilder baixas = new StringBuilder();
            for (Linha linha:linhas) {
                long valor=centavos(linha.valor);
                if (valor==0) continue;
                Produto p=linha.produto;
                long mil = linha.quantidade(valor);
                venda.add(new Estoque.Item(p, mil, p.precoVendaUnitarioCentavos()));
                if (p.getUnidadesPorPreco() > 1)
                    baixas.append("\n").append(p.getNome()).append(": ").append(linha.potes(mil));
            }
            if (venda.isEmpty()) throw new IllegalArgumentException("Informe o valor vendido por produto.");
            List<Estoque.GastoAcerto> gastos = new ArrayList<>();
            StringBuilder resumo = new StringBuilder();
            String[] meios = {"Dinheiro", "PIX", "Moeda", "Cheque", "Notinha"};
            TextField[] campos = {txtDinheiro, txtPix, txtMoeda, txtCheque, txtNotinha};
            for (int i = 0; i < campos.length; i++) {
                resumo.append(meios[i]).append(": R$ ").append(formatadorMoeda.format(lerValor(campos[i]))).append("  ");
            }
            for (GastoTemporario gasto : listaGastos) {
                gastos.add(new Estoque.GastoAcerto(gasto.motivo, gasto.valor.movePointRight(2).longValueExact()));
                resumo.append("\nGasto: ").append(gasto.motivo).append(" R$ ").append(formatadorMoeda.format(gasto.valor));
            }
            Estoque.DadosAcerto dados = new Estoque.DadosAcerto(centavos(txtDinheiro), centavos(txtPix),
                    centavos(txtMoeda), centavos(txtCheque), centavos(txtNotinha), gastos);
            resumo.append("\nDiferença: ").append(lblDiferenca.getText());
            if (!TelaInicialController.confirmar("Registrar venda de " + lblTotalProdutos.getText() + " para " + nome
                    + " e baixar o estoque?" + baixas + "\nDiferença (Líquido − Produtos): " + lblDiferenca.getText())) return;
            Estoque.registrar(operacao, nome, venda, resumo.toString(), dados);
            new Alert(Alert.AlertType.INFORMATION, "Acerto registrado e estoque atualizado.").showAndWait();
            TelaInicialController.carregarPagina("TelaFuncionario");
        } catch (Exception ex) { TelaInicialController.erro(ex); }
    }
}
