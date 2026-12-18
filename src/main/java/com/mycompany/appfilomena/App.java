package com.mycompany.appfilomena;

import com.mycompany.appfilomena.database.GerenciadorBanco;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.io.IOException;

public class App extends Application {

    private static Scene scene;
    private static Stage primaryStage; 

    @Override
public void start(Stage stage) throws IOException {
    try {
        GerenciadorBanco.inicializarBanco();
    } catch (IllegalStateException ex) {
        new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.ERROR, ex.getMessage()).showAndWait();
        return;
    }
    primaryStage = stage;
    Parent root = loadFXML("TelaInicial");
    
    // Define o tamanho da cena exatamente para o tamanho planejado (ex: 1100x700)
    scene = new Scene(root, 1180, 700);
    
    stage.setScene(scene);
    stage.setTitle("Filomena 2.0 - Painel de Controle");
    
    // SOLUÇÃO DEFINITIVA DO RESIZE: Impede que a janela mude de tamanho
    stage.setResizable(false); 
    
    stage.show();
}

    public static void setRoot(String fxml) throws IOException {
        scene.setRoot(loadFXML(fxml));
        
        if (fxml.equals("TelaVendas")) {
            primaryStage.setWidth(965);  
            primaryStage.setHeight(690); 
        } else {
            primaryStage.setWidth(915);  
            primaryStage.setHeight(640);
        }
        primaryStage.centerOnScreen(); 
    }

    private static Parent loadFXML(String fxml) throws IOException {
        FXMLLoader fxmlLoader = new FXMLLoader(App.class.getResource(fxml + ".fxml"));
        return fxmlLoader.load();
    }

    public static void main(String[] args) {
        launch();
    }
}