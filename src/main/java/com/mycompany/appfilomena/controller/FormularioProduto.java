package com.mycompany.appfilomena.controller;

import java.util.Locale;
import com.mycompany.appfilomena.database.Estoque;
import com.mycompany.appfilomena.model.Produto;
import javafx.collections.FXCollections;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import static com.mycompany.appfilomena.controller.TelaInicialController.erro;

final class FormularioProduto {
    static boolean abrir(Produto p,boolean ajuste) {
        Dialog<ButtonType> d=new Dialog<>();
        d.setTitle(ajuste?"Ajustar estoque":p==null?"Adicionar produto":"Editar produto");
        d.setHeaderText(ajuste?p.getNome()+" • "+Estoque.quantidade(p.getSaldo())+" "+p.getUnidade():d.getTitle());
        TextField produto=new TextField(p==null?"":p.getNome());
        TextField preco=new TextField(p==null?"0":String.format(Locale.ROOT,"%.2f",p.getPreco()).replace('.',','));
        TextField qtd=new TextField(ajuste?Estoque.quantidade(p.getSaldo()):"0");
        TextField motivo=new TextField();
        ComboBox<String> un=new ComboBox<>(FXCollections.observableArrayList("pote","embalagem","unidade","caixa","pacote","kg","litro","fardo"));
        un.setValue(p==null?"unidade":p.getUnidade());
        ComboBox<String> categoria=new ComboBox<>(FXCollections.observableArrayList(Estoque.CATEGORIAS));
        categoria.setValue(p==null?"Outros":p.getCategoria());
        TextField venda=new TextField(p==null || p.getVenda()==0?"":java.math.BigDecimal.valueOf(p.getVenda(),2).toPlainString().replace('.',','));
        venda.setPromptText("Configurar antes da primeira venda");
        TextField minimo=new TextField(p==null || p.getMinimo()==null?"":Estoque.quantidade(p.getMinimo()));
        minimo.setPromptText("Usar limite geral");
        VBox campos=new VBox(9);
        campos.setPrefWidth(350);
        if (ajuste) campos.getChildren().addAll(new Label("Novo saldo disponível"),qtd,new Label("Motivo do ajuste"),motivo);
        else {
            campos.getChildren().addAll(new Label("Nome do produto"),produto,new Label("Categoria"),categoria,new Label("Unidade de medida"),un,
                    new Label("Custo de compra de referência (R$)"),preco,new Label(p != null && p.getUnidadesPorPreco() > 1 ? "Preço de venda por kg (R$)" : "Preço de venda unitário (R$)"),venda,new Label("Estoque mínimo"),minimo);
            if (p==null) campos.getChildren().addAll(new Label("Saldo inicial"),qtd);
        }
        d.getDialogPane().setContent(campos);
        ButtonType salvar=new ButtonType("Salvar",ButtonBar.ButtonData.OK_DONE);
        d.getDialogPane().getButtonTypes().addAll(salvar,ButtonType.CANCEL);
        d.getDialogPane().lookupButton(salvar).addEventFilter(javafx.event.ActionEvent.ACTION,e->{
            try {
                if (ajuste) Estoque.ajustar(p,Estoque.quantidadeInteira(qtd.getText()),motivo.getText());
                else Estoque.salvar(p,produto.getText(),un.getValue(),Estoque.numero(preco.getText(),2),Estoque.quantidadeInteira(qtd.getText()),
                        categoria.getValue(),venda.getText().isBlank()?0:Estoque.numero(venda.getText(),2),
                        minimo.getText().isBlank()?null:Estoque.quantidadeInteira(minimo.getText()));
            } catch (Exception ex) { e.consume(); erro(ex); }
        });
        return d.showAndWait().orElse(null)==salvar;
    }
}
