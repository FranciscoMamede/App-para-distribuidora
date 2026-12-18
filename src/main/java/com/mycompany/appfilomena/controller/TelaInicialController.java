package com.mycompany.appfilomena.controller;

import java.io.IOException;
import java.net.URL;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.ResourceBundle;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.scene.Parent;
import javafx.scene.control.Label;
import javafx.scene.layout.AnchorPane;

public class TelaInicialController implements Initializable {

    @FXML private Label lblDataHoje;
    @FXML private AnchorPane mainContentArea;

    @FXML private Label icoHome; @FXML private Label lblHome;
    @FXML private Label icoVendas; @FXML private Label lblVendas;
    @FXML private Label icoBoletos; @FXML private Label lblBoletos;
    @FXML private Label icoFuncionario; @FXML private Label lblFuncionario;
    @FXML private Label icoHistorico; @FXML private Label lblHistorico;

    private static TelaInicialController instancia;

    @Override
    public void initialize(URL url, ResourceBundle rb) {
        if (mainContentArea != null) {
            instancia = this;
            carregarPagina("DashboardCards");
        }

        if (lblDataHoje != null) {
            LocalDate hoje = LocalDate.now();
            DateTimeFormatter formatador = DateTimeFormatter.ofPattern("EEEE, dd 'de' MMMM 'de' yyyy", new Locale("pt", "BR"));
            lblDataHoje.setText(hoje.format(formatador).toUpperCase());
        }
    }

    public static void carregarPagina(String fxml) {
        if (instancia != null && instancia.mainContentArea != null) {
            try {
                FXMLLoader loader = new FXMLLoader(instancia.getClass().getResource("/com/mycompany/appfilomena/" + fxml + ".fxml"));
                Parent root = loader.load();
                
                AnchorPane.setTopAnchor(root, 0.0);
                AnchorPane.setBottomAnchor(root, 0.0);
                AnchorPane.setLeftAnchor(root, 0.0);
                AnchorPane.setRightAnchor(root, 0.0);
                
                instancia.mainContentArea.getChildren().clear();
                instancia.mainContentArea.getChildren().add(root);
                
                instancia.alterarEstiloBotaoMenu(fxml);
                
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
    }

    private void alterarEstiloBotaoMenu(String telaAtiva) {
        String cinzaPadrao = "#475569";
        String amareloAtivo = "#f0c413";

        icoHome.setStyle("-fx-text-fill: " + cinzaPadrao + ";");
        lblHome.setStyle("-fx-text-fill: " + cinzaPadrao + "; -fx-font-weight: normal;");
        icoVendas.setStyle("-fx-text-fill: " + cinzaPadrao + ";");
        lblVendas.setStyle("-fx-text-fill: " + cinzaPadrao + "; -fx-font-weight: normal;");
        icoBoletos.setStyle("-fx-text-fill: " + cinzaPadrao + ";");
        lblBoletos.setStyle("-fx-text-fill: " + cinzaPadrao + "; -fx-font-weight: normal;");
        icoFuncionario.setStyle("-fx-text-fill: " + cinzaPadrao + ";");
        lblFuncionario.setStyle("-fx-text-fill: " + cinzaPadrao + "; -fx-font-weight: normal;");
        icoHistorico.setStyle("-fx-text-fill: " + cinzaPadrao + ";");
        lblHistorico.setStyle("-fx-text-fill: " + cinzaPadrao + "; -fx-font-weight: normal;");

        switch (telaAtiva) {
            case "DashboardCards":
                icoHome.setStyle("-fx-text-fill: " + amareloAtivo + ";");
                lblHome.setStyle("-fx-text-fill: " + amareloAtivo + "; -fx-font-weight: bold;");
                break;
            case "TelaVendas":
                icoVendas.setStyle("-fx-text-fill: " + amareloAtivo + ";");
                lblVendas.setStyle("-fx-text-fill: " + amareloAtivo + "; -fx-font-weight: bold;");
                break;
            case "TelaBoletos":
                icoBoletos.setStyle("-fx-text-fill: " + amareloAtivo + ";");
                lblBoletos.setStyle("-fx-text-fill: " + amareloAtivo + "; -fx-font-weight: bold;");
                break;
            case "TelaFuncionario":
                icoFuncionario.setStyle("-fx-text-fill: " + amareloAtivo + ";");
                lblFuncionario.setStyle("-fx-text-fill: " + amareloAtivo + "; -fx-font-weight: bold;");
                break;
            case "TelaHistoricoBoletos":
                icoHistorico.setStyle("-fx-text-fill: " + amareloAtivo + ";");
                lblHistorico.setStyle("-fx-text-fill: " + amareloAtivo + "; -fx-font-weight: bold;");
                break;
        }
    }

    // LISTA DE COMANDOS CORRIGIDA (Agora com o abrirTelaGastos)
    @FXML private void carregarDashboard(ActionEvent event) { carregarPagina("DashboardCards"); }
    @FXML private void abrirTelaVendas(ActionEvent event) { carregarPagina("TelaVendas"); }
    @FXML private void abrirTelaBoletos(ActionEvent event) { carregarPagina("TelaBoletos"); }
    @FXML private void abrirTelaFuncionario(ActionEvent event) { carregarPagina("TelaFuncionario"); }
    @FXML private void abrirTelaHistorico(ActionEvent event) { carregarPagina("TelaHistoricoBoletos"); }
    
    // O comando que estava faltando e travava a tela Home!
    @FXML private void abrirTelaGastos(ActionEvent event) { carregarPagina("TelaFuncionario"); }
}