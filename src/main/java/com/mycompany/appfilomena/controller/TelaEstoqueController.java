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
    @FXML private TableColumn<Produto,String> nome,unidade;
    @FXML private TableColumn<Produto,Long> saldo;
    @FXML private TableColumn<Produto,Produto> foto;
    @FXML private TextField busca;
    @FXML private Label aviso;
    private long baixo;
    private final ObservableList<Produto> todos=FXCollections.observableArrayList();

    @FXML private void initialize() {
        tabela.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        nome.setCellValueFactory(v->new ReadOnlyObjectWrapper<>(v.getValue().getNome()));
        unidade.setCellValueFactory(v->new ReadOnlyObjectWrapper<>(v.getValue().getUnidade()));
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
        saldo.setCellFactory(col->new TableCell<Produto,Long>() {
            protected void updateItem(Long n,boolean vazio) {
                super.updateItem(n,vazio);
                if (vazio) { setText(null); setStyle(""); return; }
                setText(Estoque.quantidade(n)+(n==0?"   •   Zerado":n<=baixo?"   •   Baixo":""));
                setStyle("-fx-font-weight:bold;-fx-text-fill:"+(n==0?"#b51e37":n<=baixo?"#985200":"#126748"));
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

    @FXML private void adicionar() { formulario(null,false); }
    @FXML private void editar() {
        Produto p=selecionado();
        if (p!=null) formulario(p,false);
    }
    @FXML private void ajustar() {
        Produto p=selecionado();
        if (p!=null) formulario(p,true);
    }

    private void formulario(Produto p,boolean ajuste) {
        Dialog<ButtonType> d=new Dialog<>();
        d.setTitle(ajuste?"Ajustar estoque":p==null?"Adicionar produto":"Editar produto");
        d.setHeaderText(ajuste?p.getNome()+" • "+Estoque.quantidade(p.getSaldo())+" "+p.getUnidade():d.getTitle());
        TextField produto=new TextField(p==null?"":p.getNome());
        TextField preco=new TextField(p==null?"0":String.format(Locale.ROOT,"%.2f",p.getPreco()).replace('.',','));
        TextField qtd=new TextField(ajuste?Estoque.quantidade(p.getSaldo()):"0");
        TextField motivo=new TextField();
        ComboBox<String> un=new ComboBox<>(FXCollections.observableArrayList("unidade","caixa","pacote","kg","litro","fardo"));
        un.setValue(p==null?"unidade":p.getUnidade());
        VBox campos=new VBox(9);
        campos.setPrefWidth(350);
        if (ajuste) campos.getChildren().addAll(new Label("Novo saldo disponível"),qtd,new Label("Motivo do ajuste"),motivo);
        else {
            campos.getChildren().addAll(new Label("Nome do produto"),produto,new Label("Unidade de medida"),un,
                    new Label("Preço unitário do romaneio (R$)"),preco);
            if (p==null) campos.getChildren().addAll(new Label("Saldo inicial"),qtd);
        }
        d.getDialogPane().setContent(campos);
        ButtonType salvar=new ButtonType("Salvar",ButtonBar.ButtonData.OK_DONE);
        d.getDialogPane().getButtonTypes().addAll(salvar,ButtonType.CANCEL);
        d.getDialogPane().lookupButton(salvar).addEventFilter(javafx.event.ActionEvent.ACTION,e->{
            try {
                if (ajuste) Estoque.ajustar(p,Estoque.numero(qtd.getText(),3),motivo.getText());
                else Estoque.salvar(p,produto.getText(),un.getValue(),Estoque.numero(preco.getText(),2),Estoque.numero(qtd.getText(),3));
            } catch (Exception ex) { e.consume(); erro(ex); }
        });
        if (d.showAndWait().orElse(null)==salvar) {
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
        String sql="SELECT o.*,m.nome,m.delta,m.unidade,m.preco_centavos,e.id cancelada FROM movimentos m JOIN operacoes o ON o.id=m.operacao "
                +"LEFT JOIN operacoes e ON e.estorna=o.id ORDER BY m.id DESC";
        try (Connection c=GerenciadorBanco.conectar(); Statement s=c.createStatement(); ResultSet r=s.executeQuery(sql)) {
            Dialog<ButtonType> d=new Dialog<>();
            d.setTitle("Movimentações de estoque");
            d.setHeaderText("Selecione uma linha para conferir a operação completa.");
            ListView<String> linhas=new ListView<>();
            List<String> ids=new ArrayList<>();
            Map<String,StringBuilder> resumo=new LinkedHashMap<>();
            Set<String> ativos=new HashSet<>();
            while (r.next()) {
                String id=r.getString("id");
                long n=r.getLong("delta");
                ids.add(id);
                String item=(n>0?"Entrada":"Saída")+"  "+Estoque.quantidade(Math.abs(n))+" "+r.getString("unidade")+" • "+r.getString("nome");
                String tipo=r.getString("tipo");
                boolean estornada=r.getString("cancelada")!=null;
                if (!tipo.equals("Estorno") && !tipo.equals("Ajuste") && !estornada) ativos.add(id);
                linhas.getItems().add(r.getString("data").substring(0,16).replace('T',' ')+"   "+tipo+" • "+r.getString("motivo")+"   "+item+(estornada?" (estornada)":""));
                resumo.putIfAbsent(id,new StringBuilder("Operação "+id+"\n"+Objects.toString(r.getString("detalhes"),"")
                        +Objects.toString(r.getString("estorna"),"")+"\n"));
                resumo.get(id).append(item);
                if (r.getObject("preco_centavos")!=null) {
                    long preco=r.getLong("preco_centavos");
                    long subtotal=Estoque.subtotal(Math.abs(n),preco);
                    resumo.get(id).append(String.format(new Locale("pt","BR"),
                            " • R$ %.2f por %s • R$ %.2f",preco/100.0,r.getString("unidade"),subtotal/100.0));
                }
                resumo.get(id).append("\n");
            }
            TextArea texto=new TextArea();
            texto.setEditable(false);
            texto.setPrefRowCount(5);
            texto.setWrapText(true);
            Button estorno=new Button("Estornar operação inteira");
            estorno.setDisable(true);
            linhas.setPlaceholder(new Label("Nenhuma movimentação registrada."));
            linhas.setPrefSize(780,300);
            linhas.getSelectionModel().selectedIndexProperty().addListener((o,a,b)->{
                if (b.intValue()<0) return;
                String id=ids.get(b.intValue());
                texto.setText(resumo.get(id).toString());
                estorno.setDisable(!ativos.contains(id));
            });
            estorno.setOnAction(e->{
                if (!confirmar("Reverter todos os itens desta operação? Para corrigir, registre novamente após o estorno.")) return;
                try {
                    Estoque.estornar(ids.get(linhas.getSelectionModel().getSelectedIndex()));
                    d.close();
                    carregar("Operação estornada.");
                } catch (SQLException ex) { erro(ex); }
            });
            d.getDialogPane().setContent(new VBox(10,linhas,texto,estorno));
            d.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
            d.showAndWait();
        } catch (SQLException e) { erro(e); }
    }
}
