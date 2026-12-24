package com.mycompany.appfilomena.controller;

import com.mycompany.appfilomena.database.Estoque;
import com.mycompany.appfilomena.model.Produto;
import com.mycompany.appfilomena.database.Estoque.ResumoCompraHistorico;
import static com.mycompany.appfilomena.controller.HistoricoAcertosController.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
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
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;

public class TelaVendasController implements Initializable {

    @FXML private VBox containerLinhasProdutos; 
    @FXML private Label lblTotalVenda;
    @FXML private Button btnFinalizar;

    private List<Produto> listaProdutos = new ArrayList<>();
    private Map<Integer, TextField> mapaCamposQuantidade = new HashMap<>();
    private final Map<Integer, Label> avisosBonus = new HashMap<>();
    private Map<Integer, Label> mapaLabelsSubtotal = new HashMap<>(); 
    
    // Formatador para a Tela de Vendas
    private DecimalFormat formatadorMoeda;

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        configurarFormatador();
        configurarHistorico();
        carregarProdutosDoBanco();
        renderizarLinhasRomaneio();
    }
    
    private void configurarFormatador() {
        DecimalFormatSymbols simbolos = new DecimalFormatSymbols(new Locale("pt", "BR"));
        simbolos.setGroupingSeparator('.');
        simbolos.setDecimalSeparator(',');
        formatadorMoeda = new DecimalFormat("#,##0.00", simbolos);
    }


    private Integer produtoSelecionado;

    private void selecionar(Produto produto, HBox linha) {
        produtoSelecionado = produto.getId();
        containerLinhasProdutos.getChildren().forEach(n -> n.getStyleClass().remove("selecionada"));
        linha.getStyleClass().add("selecionada");
    }

    @FXML private void editar() {
        Produto produto = listaProdutos.stream().filter(p -> Integer.valueOf(p.getId()).equals(produtoSelecionado))
                .findFirst().orElse(null);
        if (produto == null) {
            List<String> nomes = new ArrayList<>();
            listaProdutos.forEach(p -> nomes.add(p.getNome()));
            if (nomes.isEmpty()) {
                TelaInicialController.erro(new IllegalArgumentException("Adicione um produto antes de editar."));
                return;
            }
            ChoiceDialog<String> escolha = new ChoiceDialog<>(nomes.get(0), nomes);
            escolha.setTitle("Editar produto");
            escolha.setHeaderText("Escolha o produto que deseja editar");
            var resposta = escolha.showAndWait();
            if (resposta.isEmpty()) return;
            produto = listaProdutos.get(nomes.indexOf(resposta.get()));
        }
        abrirFormulario(produto);
    }

    @FXML private void adicionar() {
        abrirFormulario(null);
    }

    private void abrirFormulario(Produto produto) {
        if (!FormularioProduto.abrir(produto, false)) return;
        if (produto != null) produtoSelecionado = produto.getId();
        recarregarProdutos();
    }

    @FXML private void alterarPrecos() {
        if (FormularioPrecos.abrir()) recarregarProdutos();
    }

    private void recarregarProdutos() {
        Map<Integer,String> valores = new HashMap<>();
        mapaCamposQuantidade.forEach((id,campo)->valores.put(id,campo.getText()));
        carregarProdutosDoBanco();
        renderizarLinhasRomaneio();
        mapaCamposQuantidade.forEach((id,campo)->campo.setText(valores.getOrDefault(id,"")));
        atualizarValoresLinha();
    }

    private void carregarProdutosDoBanco() {
        try {
            listaProdutos = Estoque.produtos();
        } catch (Exception ex) { TelaInicialController.erro(ex); }
    }

    private void renderizarLinhasRomaneio() {
        mapaCamposQuantidade.clear();
        mapaLabelsSubtotal.clear();
        avisosBonus.clear();
        containerLinhasProdutos.getChildren().clear();
        boolean alternarCor = false;

        for (Produto produto : listaProdutos) {
            HBox linha = new HBox();
            linha.setAlignment(Pos.CENTER_LEFT);
            linha.getStyleClass().add("linha-romaneio");
            if (alternarCor) linha.getStyleClass().add("alternada");
            alternarCor = !alternarCor;

            Label lblNome = new Label(produto.getNome().toUpperCase());
            lblNome.setPrefWidth(290);
            lblNome.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(lblNome, javafx.scene.layout.Priority.ALWAYS);
            lblNome.setWrapText(true);
            lblNome.getStyleClass().add("nome-item");
            
            // Formatando o preço unitário do produto na tabela
            Label lblPrecoUnit = new Label("R$ " + formatadorMoeda.format(produto.getPreco()));
            lblPrecoUnit.setPrefWidth(150);
            lblPrecoUnit.setAlignment(Pos.CENTER);
            lblPrecoUnit.getStyleClass().add("descricao");

            TextField txtQtd = new TextField();
            txtQtd.setPromptText("0 " + produto.getUnidade());
            txtQtd.setPrefWidth(140);
            txtQtd.setAlignment(Pos.CENTER);
            txtQtd.getStyleClass().add("quantidade");

            Label bonus = new Label();
            bonus.getStyleClass().add("bonificacao");
            bonus.setWrapText(true);
            bonus.visibleProperty().bind(bonus.textProperty().isNotEmpty());
            bonus.managedProperty().bind(bonus.visibleProperty());
            avisosBonus.put(produto.getId(), bonus);
            txtQtd.setMaxWidth(140);
            VBox boxQtd = new VBox(2, txtQtd, bonus);
            boxQtd.setPrefWidth(180);
            boxQtd.setAlignment(Pos.CENTER);

            Label lblSubtotal = new Label("R$ 0,00");
            lblSubtotal.setPrefWidth(180);
            lblSubtotal.setAlignment(Pos.CENTER_RIGHT);
            lblSubtotal.getStyleClass().add("forte");

            txtQtd.textProperty().addListener((observable, oldValue, newValue) -> {
                atualizarValoresLinha();
            });

            mapaCamposQuantidade.put(produto.getId(), txtQtd);
            mapaLabelsSubtotal.put(produto.getId(), lblSubtotal);

            linha.getChildren().addAll(lblNome, lblPrecoUnit, boxQtd, lblSubtotal);
            linha.setOnMouseClicked(event -> selecionar(produto, linha));
            txtQtd.focusedProperty().addListener((obs, antes, foco) -> {
                if (foco) selecionar(produto, linha);
            });
            if (Integer.valueOf(produto.getId()).equals(produtoSelecionado))
                linha.getStyleClass().add("selecionada");
            containerLinhasProdutos.getChildren().add(linha);
        }
    }

    private final String operacao = java.util.UUID.randomUUID().toString();

    private List<Estoque.Item> calcular() {
        List<Estoque.Item> itens = new ArrayList<>();
        long total = 0;
        for (Produto p : listaProdutos) {
            String texto = mapaCamposQuantidade.get(p.getId()).getText();
            Label aviso = avisosBonus.get(p.getId());
            aviso.setText("");
            long mil = texto.isBlank() ? 0 : Estoque.quantidadeInteira(texto);
            long preco = Math.round(p.getPreco() * 100);
            long valor = Estoque.subtotal(mil, preco);
            mapaLabelsSubtotal.get(p.getId()).setText("R$ " + formatadorMoeda.format(valor / 100.0));
            total = Math.addExact(total, valor);
            if (mil > 0) {
                long entrada = Estoque.calcularQuantidadeComBonificacao(mil, p.getCategoria(), p.getUnidade());
                long bonus = entrada - mil;
                if (Estoque.temBonificacao(p.getCategoria()))
                    aviso.setText("+" + Estoque.quantidade(bonus) + " bonif. → " + Estoque.quantidade(entrada) + " no estoque");
                itens.add(new Estoque.Item(p, mil, preco, bonus));
            }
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
            String resumo = Estoque.resumoBonificacoes(itens);
            String pergunta = "Registrar compra de " + lblTotalVenda.getText() + " e dar entrada no estoque?";
            if (!resumo.isEmpty()) pergunta += "\n\nBonificação de 1% sem custo. Apenas a quantidade digitada será cobrada.\n" + resumo;
            if (!TelaInicialController.confirmar(pergunta)) return;
            Estoque.registrar(operacao, null, itens, "");
            new Alert(Alert.AlertType.INFORMATION, "Compra registrada e estoque atualizado.").showAndWait();
            TelaInicialController.carregarPagina("TelaVendas");
        } catch (Exception ex) { TelaInicialController.erro(ex); }
    }

    @FXML private Tab abaCompras;
    @FXML private ListView<ResumoCompraHistorico> compras;
    @FXML private ScrollPane rolagemCompras;
    @FXML private VBox relatorioCompra;
    private static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private void configurarHistorico() {
        compras.setPlaceholder(new Label("Nenhuma compra neste período."));
        compras.setCellFactory(lista -> new ListCell<>() {
            @Override protected void updateItem(ResumoCompraHistorico compra, boolean vazio) {
                super.updateItem(compra, vazio);
                setGraphic(null);
                if (vazio || compra == null) return;
                int n = compra.itens.size();
                VBox info = new VBox(3, texto(DATA.format(compra.data), "forte"),
                        texto(n + (n == 1 ? " produto" : " produtos"), "descricao"));
                HBox topo = linha(info, compra.totalPagoCentavos, "forte");
                Label id = texto("#" + compra.id + (compra.hora == null ? "" : " • " + compra.hora), "identificador");
                VBox card = new VBox(5, topo, id);
                card.getStyleClass().add("fechamento");
                card.prefWidthProperty().bind(lista.widthProperty().subtract(28));
                card.setMinWidth(0);
                setGraphic(card);
            }
        });
        compras.getSelectionModel().selectedItemProperty().addListener((o,a,h) -> mostrarCompra(h));
        abaCompras.setOnSelectionChanged(e -> {
            if (abaCompras.isSelected()) atualizarCompras();
        });
        // A tela também é recriada após finalizar o romaneio.
        atualizarCompras();
    }

    private void atualizarCompras() {
        compras.getItems().clear();
        mostrarCompra(null);
        try {
            compras.getItems().setAll(Estoque.historicoCompras(LocalDate.now()));
        } catch (java.sql.SQLException | ArithmeticException ex) {
            TelaInicialController.erro(ex);
        }
    }

    private VBox indicador(String titulo, String valor, String estilo) {
        VBox bloco = new VBox(4, texto(titulo, "legenda"), texto(valor, estilo));
        bloco.getStyleClass().add("mini-acerto");
        bloco.setPrefWidth(1);
        bloco.setMinWidth(0);
        HBox.setHgrow(bloco, Priority.ALWAYS);
        return bloco;
    }

    private void linhaCompra(GridPane grade, int linha, boolean bonus, String... valores) {
        for (int i = 0; i < valores.length; i++) {
            String estilo = linha == 0 || i == 5 ? "forte" : i == 2 && bonus ? "positivo" : "descricao";
            Label campo = texto(valores[i], estilo);
            campo.setMinWidth(0);
            campo.setMaxWidth(Double.MAX_VALUE);
            campo.setAlignment(i == 0 ? Pos.CENTER_LEFT : Pos.CENTER_RIGHT);
            campo.setTextAlignment(i == 0 ? javafx.scene.text.TextAlignment.LEFT : javafx.scene.text.TextAlignment.RIGHT);
            grade.add(campo, i, linha);
        }
    }

    private void mostrarCompra(ResumoCompraHistorico compra) {
        var conteudo = relatorioCompra.getChildren();
        conteudo.clear();
        rolagemCompras.setVvalue(0);
        if (compra == null) {
            conteudo.add(texto("Selecione um romaneio de compra na lista ao lado para visualizar todos os detalhes.", "descricao"));
            return;
        }
        conteudo.add(texto("Romaneio #" + compra.id + " • " + DATA.format(compra.data)
                + (compra.hora == null ? "" : " às " + compra.hora), "forte"));
        boolean bonus = compra.bonificacaoMil > 0;
        conteudo.add(new HBox(6, indicador("Total pago", reais(compra.totalPagoCentavos), "forte"),
                indicador("Produtos", Integer.toString(compra.itens.size()), "forte"),
                indicador("Bonificação total", bonus ? "+" + Estoque.quantidade(compra.bonificacaoMil) + " un." : "0",
                        bonus ? "positivo" : "descricao")));
        conteudo.add(texto("Produtos comprados", "forte"));
        GridPane grade = new GridPane();
        grade.getStyleClass().add("itens-compra");
        for (int largura : new int[]{25, 15, 11, 15, 15, 19}) {
            ColumnConstraints coluna = new ColumnConstraints();
            coluna.setPercentWidth(largura);
            grade.getColumnConstraints().add(coluna);
        }
        linhaCompra(grade, 0, false, "Produto", "Qtd. paga", "Bonif.", "Estoque (+)", "Custo unit.", "Subtotal pago");
        int indice = 0;
        for (var item : compra.itens) {
            linhaCompra(grade, ++indice, item.bonificacaoMil > 0, item.nome,
                    Estoque.quantidade(item.qtdPagaMil) + " " + item.unidade,
                    item.bonificacaoMil > 0 ? "+" + Estoque.quantidade(item.bonificacaoMil) : "—",
                    Estoque.quantidade(item.qtdEntrouMil) + " " + item.unidade,
                    reais(item.precoUnitarioCentavos), reais(item.subtotalPagoCentavos));
        }
        conteudo.addAll(grade, new Separator(), linha(texto("Total geral pago", "forte"), compra.totalPagoCentavos, "forte"));
    }
}
