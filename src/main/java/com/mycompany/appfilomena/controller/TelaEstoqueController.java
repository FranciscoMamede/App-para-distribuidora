package com.mycompany.appfilomena.controller;

import com.mycompany.appfilomena.database.*;
import com.mycompany.appfilomena.model.Produto;
import java.sql.*;
import java.util.*;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.*;
import javafx.collections.transformation.FilteredList;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.shape.SVGPath;
import static com.mycompany.appfilomena.controller.TelaInicialController.*;

public class TelaEstoqueController {
    @FXML private TableView<Produto> tabela;
    @FXML private TableColumn<Produto,String> nome,unidade,custo;
    @FXML private TableColumn<Produto,Long> saldo, real, diferenca;
    @FXML private TableColumn<Produto,Produto> foto;
    @FXML private TextField busca;
    @FXML private Label aviso;
    private long baixo;
    private final ObservableList<Produto> todos=FXCollections.observableArrayList();

    @FXML private void initialize() {
        tabela.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        nome.setCellValueFactory(v->new ReadOnlyObjectWrapper<>(v.getValue().getNome()));
        unidade.setCellValueFactory(v->new ReadOnlyObjectWrapper<>(v.getValue().getUnidade()));
        custo.setCellValueFactory(v->new ReadOnlyObjectWrapper<>(String.format(new Locale("pt","BR"),"R$ %.2f",v.getValue().getPreco())));
        saldo.setCellValueFactory(v->new ReadOnlyObjectWrapper<>(v.getValue().getSaldo()));
        foto.setCellValueFactory(v->new ReadOnlyObjectWrapper<>(v.getValue()));
        foto.setCellFactory(col->new TableCell<Produto,Produto>() {
            final SVGPath caixa=new SVGPath();
            { caixa.setContent("M1 6 L6 1 H11 V6 Z M13 1 H18 L23 6 H13 Z M1 8 H23 V23 H1 Z M8 11 V14 H16 V11 Z");
              caixa.setStyle("-fx-fill:#8b6940"); }
            protected void updateItem(Produto p,boolean vazio) {
                super.updateItem(p,vazio);
                setGraphic(vazio?null:caixa);
            }
        });
        real.setCellValueFactory(v -> new ReadOnlyObjectWrapper<>(v.getValue().getEstoqueRealMil()));
        diferenca.setCellValueFactory(v -> new ReadOnlyObjectWrapper<>(v.getValue().getDiferencaMil()));
        for (var coluna : List.of(saldo, real, diferenca)) coluna.setCellFactory(this::celulaQuantidade);
        nome.setCellFactory(col -> new TableCell<Produto,String>() {
            { setWrapText(true); }
            protected void updateItem(String texto, boolean vazio) {
                super.updateItem(texto, vazio);
                setText(vazio ? null : texto);
            }
        });
        FilteredList<Produto> filtro=new FilteredList<>(todos);
        busca.textProperty().addListener((o,a,b)->filtro.setPredicate(p->
                p.getNome().toLowerCase(Locale.ROOT).contains(b.strip().toLowerCase(Locale.ROOT))));
        var ordenada=new javafx.collections.transformation.SortedList<>(filtro);
        ordenada.comparatorProperty().bind(tabela.comparatorProperty());
        tabela.setItems(ordenada);
        carregar("Selecione um produto para alterar");
    }

    private TableCell<Produto,Long> celulaQuantidade(TableColumn<Produto,Long> coluna) {
        return new TableCell<Produto,Long>() {
            @Override protected void updateItem(Long n, boolean vazio) {
                super.updateItem(n, vazio);
                setStyle("");
                setGraphic(null);
                setTooltip(null);
                if (vazio || n == null || getTableRow() == null || getTableRow().getItem() == null) {
                    setText(null);
                    return;
                }
                String texto = Estoque.quantidade(n);
                if (coluna == saldo) {
                    Long minimo = getTableRow().getItem().getMinimo();
                    boolean alerta = n <= (minimo == null ? baixo : minimo);
                    String aviso = n == 0 ? " • Zerado" : alerta ? " • Baixo" : "";
                    if (getTableRow().getItem().isEstoqueArredondado()) {
                        HBox grupo = HistoricoAcertosController.quantidade(texto, true);
                        if (alerta) grupo.getChildren().add(new Label(aviso));
                        grupo.getStyleClass().add(n == 0 ? "zerado" : alerta ? "baixo" : "disponivel");
                        setText(null);
                        setGraphic(grupo);
                        setTooltip(new Tooltip("Este saldo contém quantidade arredondada para cima em venda (ex.: 30,1 → 31)."));
                        return;
                    }
                    texto += aviso;
                    destacar(n == 0 ? "#b51e37" : alerta ? "#985200" : "#126748");
                } else if (coluna == diferenca) {
                    destacar(n < 0 ? "#b51e37" : n == 0 ? "#126748" : "#985200");
                }
                setText(texto);
            }
            private void destacar(String cor) {
                setStyle("-fx-font-weight:bold;-fx-text-fill:" + cor);
            }
        };
    }

    private void carregar(String mensagem) {
        try {
            baixo=limite();
            todos.setAll(Estoque.produtos());
            aviso.setText(mensagem);
        } catch (SQLException e) { erro(e); }
    }

    private Produto selecionado() {
        Produto p=tabela.getSelectionModel().getSelectedItem();
        if (p==null) aviso.setText("Selecione um produto na tabela.");
        return p;
    }

    @FXML private void alterarPrecos() {
        if (FormularioPrecos.abrir()) carregar("Preços atualizados.");
    }

    @FXML private void adicionar() { formulario(null,false); }
    @FXML private void editar() {
        Produto p=selecionado();
        if (p!=null) formulario(p,false);
    }
    @FXML private void alterarEstoqueReal() {
        if (FormularioEstoqueReal.abrir(tabela.getSelectionModel().getSelectedItem()))
            carregar("Contagem física salva.");
    }

    @FXML private void ajustar() {
        Produto p=selecionado();
        if (p!=null) formulario(p,true);
    }

    private void formulario(Produto p,boolean ajuste) {
        if (FormularioProduto.abrir(p,ajuste)) {
            busca.clear();
            carregar("Alterações salvas.");
        }
    }

    @FXML private void excluir() {
        Produto p=selecionado();
        if (p!=null && confirmar("Excluir "+p.getNome()+"? O histórico será preservado.")) {
            try {
                Estoque.excluir(p);
                carregar("Produto excluído.");
            } catch (SQLException e) { erro(e); }
        }
    }

    @FXML private void historico() {
        String sql="SELECT o.*,m.produto,m.nome,m.delta,m.bonificacao_mil,m.unidade,m.preco_centavos,m.arredondado,m.valor_centavos,e.id cancelada FROM lancamentos_estoque m JOIN operacoes o ON o.id=m.operacao "
                +"LEFT JOIN operacoes e ON e.estorna=o.id ORDER BY m.id DESC,m.evento DESC";
        try (Connection c=GerenciadorBanco.conectar(); Statement s=c.createStatement(); ResultSet r=s.executeQuery(sql)) {
            Dialog<ButtonType> d=new Dialog<>();
            d.setTitle("Movimentações de estoque");
            d.setHeaderText("Selecione uma linha para conferir a operação completa.");
            ListView<String> linhas=new ListView<>();
            d.getDialogPane().getStylesheets().add(getClass().getResource("/com/mycompany/appfilomena/painel.css").toExternalForm());
            linhas.setCellFactory(l -> new ListCell<>() {
                @Override protected void updateItem(String item, boolean vazio) {
                    super.updateItem(item, vazio);
                    setGraphic(null);
                    setText(null);
                    if (vazio || item == null) return;
                    int marca = item.indexOf('★');
                    if (marca < 0) setText(item);
                    else {
                        HBox grupo = HistoricoAcertosController.quantidade(item.substring(0, marca), true);
                        grupo.getChildren().add(new Label(item.substring(marca + 1)));
                        setGraphic(grupo);
                    }
                }
            });
            List<String> ids=new ArrayList<>();
            Map<String,StringBuilder> resumo=new LinkedHashMap<>();
            List<Integer> produtos=new ArrayList<>();
            List<String> rotulos=new ArrayList<>();
            Set<String> ativos=new HashSet<>();
            while (r.next()) {
                String id=r.getString("id");
                long n=r.getLong("delta");
                ids.add(id);
                produtos.add(r.getInt("produto"));
                String item=(n>0?"Entrada":n<0?"Saída":"Sem alteração de saldo")+"  "+Estoque.quantidade(Math.abs(n))+(r.getBoolean("arredondado")?"★":"")+" "+r.getString("unidade")+" • "+r.getString("nome");
                String tipo=r.getString("tipo");
                boolean estornada=r.getString("cancelada")!=null;
                rotulos.add(r.getString("nome")+(tipo.equals("Venda")?" • Novo valor vendido (R$)":" • Nova quantidade comprada ("+r.getString("unidade")+")"));
                if ((tipo.equals("Compra") || tipo.equals("Venda")) && !estornada) ativos.add(id);
                linhas.getItems().add((n>0?"↑  ":n<0?"↓  ":"•  ")+r.getString("data").substring(0,16).replace('T',' ')+"   "+tipo+" • "+r.getString("motivo")+"   "+item+(estornada?" (estornada)":""));
                resumo.putIfAbsent(id,new StringBuilder("Operação "+id+"\n"+Objects.toString(r.getString("detalhes"),"")
                        +Objects.toString(r.getString("estorna"),"")+"\n"));
                resumo.get(id).append(item.replace('★','*'));
                long bonus = r.getLong("bonificacao_mil");
                if (bonus != 0) resumo.get(id).append(" (").append(Estoque.quantidade(Math.abs(n - bonus)))
                        .append(" comprada + ").append(Estoque.quantidade(Math.abs(bonus))).append(" bonificação)");
                if (r.getObject("preco_centavos")!=null) {
                    long preco=r.getLong("preco_centavos");
                    long subtotal=r.getObject("valor_centavos") != null ? r.getLong("valor_centavos") : Estoque.subtotal(Math.abs(n - bonus),preco);
                    resumo.get(id).append(String.format(new Locale("pt","BR"),
                            " • R$ %,.2f por %s • R$ %,.2f",java.math.BigDecimal.valueOf(preco,2),
                            r.getString("unidade"),java.math.BigDecimal.valueOf(subtotal,2)));
                }
                resumo.get(id).append("\n");
            }
            FilteredList<String> filtro=new FilteredList<>(linhas.getItems());
            linhas.setItems(filtro);
            ComboBox<String> sentido=new ComboBox<>(FXCollections.observableArrayList("Todas","Entradas","Saídas"));
            sentido.setValue("Todas");
            TextArea texto=new TextArea();
            texto.setEditable(false);
            texto.setPrefRowCount(5);
            texto.setWrapText(true);
            Button estorno=new Button("Estornar operação inteira");
            Button editar=new Button("Corrigir item");
            editar.disableProperty().bind(estorno.disableProperty());
            editar.setOnAction(event->{
                int i=filtro.getSourceIndex(linhas.getSelectionModel().getSelectedIndex());
                TextInputDialog campo=new TextInputDialog();
                campo.setTitle("Corrigir item da operação");
                campo.setHeaderText(rotulos.get(i));
                campo.showAndWait().ifPresent(valor->{
                    try {
                        Estoque.corrigir(ids.get(i),produtos.get(i),valor);
                        d.close();
                        carregar("Operação conferida.");
                    } catch (Exception ex) { erro(ex); }
                });
            });
            sentido.setOnAction(event->{
                linhas.getSelectionModel().clearSelection();
                texto.clear();
                estorno.setDisable(true);
                String inicio=sentido.getValue().equals("Entradas")?"↑":sentido.getValue().equals("Saídas")?"↓":"";
                filtro.setPredicate(linha->linha.startsWith(inicio));
            });
            estorno.setDisable(true);
            linhas.setPlaceholder(new Label("Nenhuma movimentação registrada."));
            linhas.setPrefSize(780,300);
            linhas.getSelectionModel().selectedIndexProperty().addListener((o,a,b)->{
                if (b.intValue()<0) return;
                String id=ids.get(filtro.getSourceIndex(b.intValue()));
                texto.setText(resumo.get(id).toString());
                estorno.setDisable(!ativos.contains(id));
            });
            estorno.setOnAction(e->{
                if (!confirmar("Reverter todos os itens desta operação? O histórico será mantido.")) return;
                try {
                    Estoque.estornar(ids.get(filtro.getSourceIndex(linhas.getSelectionModel().getSelectedIndex())));
                    d.close();
                    carregar("Operação estornada.");
                } catch (SQLException ex) { erro(ex); }
            });
            d.getDialogPane().setContent(new VBox(10,sentido,linhas,texto,new HBox(12,editar,estorno)));
            d.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
            d.showAndWait();
        } catch (SQLException e) { erro(e); }
    }
}
