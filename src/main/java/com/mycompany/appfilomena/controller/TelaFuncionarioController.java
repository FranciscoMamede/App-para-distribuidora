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
    @FXML private Tab abaResumo, abaHistorico;
    @FXML private HistoricoAcertosController historicoController;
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
        abaHistorico.setOnSelectionChanged(e -> {
            if (abaHistorico.isSelected()) historicoController.atualizar();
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
                real.setMinWidth(Region.USE_PREF_SIZE);
                VBox descricao = new VBox(2, nome);
                descricao.getChildren().add(linha.detalhe);
                HBox bloco=new HBox(8,descricao,real,new VBox(2,linha.valor,linha.previa));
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
        BigDecimal recebido = null;
        lblLiquido.setText("—");
        lblLiquido.getStyleClass().removeAll("positivo", "negativo");
        lblDiferenca.setText("—");
        lblDiferenca.getStyleClass().removeAll("positivo", "negativo", "sobra");
        try {
            recebido=lerValor(txtDinheiro).add(lerValor(txtPix)).add(lerValor(txtMoeda))
                    .add(lerValor(txtCheque)).add(lerValor(txtNotinha));
            lblTotalRecebido.setText("R$ " + formatadorMoeda.format(recebido));
        } catch (IllegalArgumentException ex) {
            lblTotalRecebido.setText("Revise os valores");
            lblLiquido.setText("—");
        }
        try {
            BigDecimal total=BigDecimal.ZERO;
            for (Linha linha:linhas) total=total.add(lerValor(linha.valor));
            lblTotalProdutos.setText("R$ " + formatadorMoeda.format(total));
            BigDecimal liquido = total.subtract(totalGastosAcumulados);
            lblLiquido.getStyleClass().add(liquido.signum() < 0 ? "negativo" : "positivo");
            lblLiquido.setText("R$ " + formatadorMoeda.format(liquido));
            if (recebido != null) {
                BigDecimal diferenca = recebido.subtract(liquido);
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

        final VBox previa = new VBox();

        Estoque.ConversaoVenda converter(long total) {
            return Estoque.converterVenda(total, produto.getVenda(), produto.getUnidade(),
                    produto.getNome(), produto.getUnidadesPorPreco());
        }

        String pesoBarra() {
            switch (produto.getNome()) {
                case "Queijo Mussarela Barra G": return "4,2 kg";
                case "Queijo Mussarela Barra Pequena": return "2,4 kg";
                default: return null;
            }
        }

        String unidade() {
            return pesoBarra() == null ? produto.getUnidade() : "barra";
        }

        String unidadeVenda(long mil) {
            String unidade = unidade();
            if (mil > 1000 && List.of("pote", "barra", "litro", "unidade", "caixa", "pacote").contains(unidade))
                return unidade + "s";
            return unidade;
        }

        void atualizarDetalhe() {
            previa.getChildren().clear();
            try {
                long total = centavos(valor);
                if (total == 0) return;
                var venda = converter(total);
                String qtd = Estoque.quantidade(venda.quantidadeMil);
                HBox resultado = HistoricoAcertosController.quantidade("→ " + qtd + " " + unidadeVenda(venda.quantidadeMil), venda.arredondado);
                if (venda.arredondado) {
                    BigDecimal bruto = BigDecimal.valueOf(total).multiply(BigDecimal.valueOf(produto.getUnidadesPorPreco()))
                            .divide(BigDecimal.valueOf(produto.getVenda()), 6, java.math.RoundingMode.DOWN);
                    Tooltip.install(resultado, new Tooltip("Valor não exato: " + bruto.stripTrailingZeros().toPlainString()
                            .replace('.', ',') + " arredondado para cima → " + qtd));
                }
                previa.getChildren().add(resultado);
            } catch (IllegalArgumentException ex) {
                previa.getChildren().add(new Label(produto.getVenda() <= 0 ? "Sem preço" : "Revise o valor"));
            }
        }

        Linha(Produto produto) {
            this.produto = produto;
            valor.setId("valor"+produto.getId());
            valor.setPromptText("0,00");
            valor.setPrefWidth(115);
            String preco = "R$ " + formatadorMoeda.format(BigDecimal.valueOf(produto.getVenda(), 2));
            String unitario = "R$ " + formatadorMoeda.format(BigDecimal.valueOf(produto.precoVendaUnitarioCentavos(), 2));
            String legenda = produto.getVenda() <= 0 ? "Sem preço de venda definido" :
                    produto.getUnidadesPorPreco() > 1 ? preco + "/kg • " + unitario + "/" + unidade() :
                    preco + "/" + unidade() + (pesoBarra() == null ? "" : " (" + pesoBarra() + ")");
            valor.setTooltip(new Tooltip(legenda));
            detalhe.setText(legenda);
            detalhe.getStyleClass().add(produto.getVenda() <= 0 ? "legenda" : "preco-pote");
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
                var conversao = linha.converter(valor);
                venda.add(new Estoque.Item(p, conversao));
                baixas.append("\n").append(p.getNome()).append(": ").append(Estoque.quantidade(conversao.quantidadeMil))
                        .append(" ").append(linha.unidadeVenda(conversao.quantidadeMil)).append(conversao.arredondado ? " *" : "");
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
            if (venda.stream().anyMatch(i -> i.arredondado)) baixas.append("\n* Quantidades arredondadas para cima.");
            if (!TelaInicialController.confirmar("Registrar venda para " + nome + " e baixar o estoque?" + baixas
                    + "\n\nTotal recebido na rua: " + lblTotalRecebido.getText()
                    + "\nVenda de produtos: " + lblTotalProdutos.getText()
                    + "\nGastos: " + lblTotalGastos.getText()
                    + "\nProdutos − Gastos: " + lblLiquido.getText()
                    + "\nDiferença: " + lblDiferenca.getText())) return;
            Estoque.registrar(operacao, nome, venda, resumo.toString(), dados);
            new Alert(Alert.AlertType.INFORMATION, "Acerto registrado e estoque atualizado.").showAndWait();
            TelaInicialController.carregarPagina("TelaFuncionario");
        } catch (Exception ex) { TelaInicialController.erro(ex); }
    }
}
