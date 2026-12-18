package com.mycompany.appfilomena.controller;

import com.mycompany.appfilomena.database.*;
import java.sql.*;
import javafx.event.ActionEvent;
import javafx.fxml.*;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.layout.*;

public class TelaInicialController {
    @FXML private AnchorPane mainContentArea;
    private static TelaInicialController instancia;

    @FXML private void initialize() {
        instancia=this;
        carregarPagina("DashboardCards");
    }

    @FXML private void navegar(ActionEvent e) {
        Button b=(Button)e.getSource();
        String destino=(String)b.getUserData();
        if ("sair".equals(destino)) {
            if (confirmar("Sair do AppFilomena?")) javafx.application.Platform.exit();
        } else if ("config".equals(destino)) {
            try (Connection c=GerenciadorBanco.conectar(); Statement s=c.createStatement()) {
                TextInputDialog d=new TextInputDialog(Estoque.quantidade(limite()));
                d.setTitle("Configurações");
                d.setHeaderText("Avisar quando o estoque for igual ou inferior a");
                var resposta=d.showAndWait();
                if (resposta.isPresent()) {
                    s.executeUpdate("UPDATE preferencias SET limite="+Estoque.numero(resposta.get(),3)+" WHERE id=1");
                    if (mainContentArea.lookup("#tabela")!=null) carregarPagina("TelaEstoque");
                }
            } catch (Exception ex) { erro(ex); }
        } else carregarPagina(destino);
    }

    static long limite() throws SQLException {
        try (Connection c=GerenciadorBanco.conectar(); Statement s=c.createStatement();
             ResultSet r=s.executeQuery("SELECT limite FROM preferencias WHERE id=1")) {
            return r.getLong(1);
        }
    }

    static boolean confirmar(String texto) {
        ButtonType sim=new ButtonType("Confirmar",ButtonBar.ButtonData.YES);
        ButtonType cancelar=new ButtonType("Cancelar",ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert alerta=new Alert(Alert.AlertType.CONFIRMATION,texto,sim,cancelar);
        alerta.setTitle("AppFilomena");
        alerta.setHeaderText(null);
        return alerta.showAndWait().orElse(cancelar)==sim;
    }

    static void erro(Exception ex) {
        new Alert(Alert.AlertType.ERROR,ex.getMessage()).showAndWait();
    }

    public static void carregarPagina(String fxml) {
        try {
            Parent root=FXMLLoader.load(TelaInicialController.class.getResource("/com/mycompany/appfilomena/"+fxml+".fxml"));
            AnchorPane.setTopAnchor(root,0.0);
            AnchorPane.setBottomAnchor(root,0.0);
            AnchorPane.setLeftAnchor(root,0.0);
            AnchorPane.setRightAnchor(root,0.0);
            instancia.mainContentArea.getChildren().setAll(root);
            BorderPane painel=(BorderPane)instancia.mainContentArea.getParent();
            for (var node:((VBox)painel.getLeft()).getChildren()) {
                node.getStyleClass().remove("ativa");
                if (fxml.equals(node.getUserData())) node.getStyleClass().add("ativa");
            }
        } catch (Exception e) {
            e.printStackTrace();
            erro(e);
        }
    }
}
