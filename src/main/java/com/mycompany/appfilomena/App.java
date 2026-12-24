package com.mycompany.appfilomena;

import com.mycompany.appfilomena.database.GerenciadorBanco;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.collections.ListChangeListener;
import javafx.scene.control.DialogPane;
import javafx.stage.Screen;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;

import java.io.IOException;

public class App extends Application {

    private static Scene scene;

    @Override
    public void start(Stage stage) throws IOException {
        // Os diálogos têm cenas próprias e não herdam a folha de estilos da janela principal.
        String painel = App.class.getResource("painel.css").toExternalForm();
        Window.getWindows().addListener((ListChangeListener<Window>) mudanca -> {
            while (mudanca.next()) {
                for (Window janela : mudanca.getAddedSubList()) {
                    if (janela.getScene() == null) continue;
                    Parent raiz = janela.getScene().getRoot();
                    if (raiz instanceof DialogPane && !raiz.getStylesheets().contains(painel))
                        raiz.getStylesheets().add(painel);
                }
            }
        });
        try {
            GerenciadorBanco.inicializarBanco();
        } catch (IllegalStateException ex) {
            new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.ERROR, ex.getMessage()).showAndWait();
            return;
        }
        scene = new Scene(loadFXML("TelaInicial"));
        stage.setScene(scene);
        stage.setTitle("Filomena 2.0 - Painel de Controle");
        stage.setResizable(true);
        var bounds = Screen.getPrimary().getVisualBounds();
        stage.setMinWidth(Math.min(1100, bounds.getWidth()));
        stage.setMinHeight(Math.min(720, bounds.getHeight()));
        stage.setWidth(Math.max(stage.getMinWidth(), Math.min(1280, bounds.getWidth() - 40)));
        stage.setHeight(Math.max(stage.getMinHeight(), Math.min(800, bounds.getHeight() - 40)));
        stage.setFullScreenExitHint("Pressione F11 ou Esc para sair da tela cheia");
        scene.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.F11) {
                stage.setFullScreen(!stage.isFullScreen());
                event.consume();
            }
        });
        stage.show();
        stage.centerOnScreen();
    }

    public static void setRoot(String fxml) throws IOException {
        scene.setRoot(loadFXML(fxml));
    }

    private static Parent loadFXML(String fxml) throws IOException {
        FXMLLoader fxmlLoader = new FXMLLoader(App.class.getResource(fxml + ".fxml"));
        return fxmlLoader.load();
    }

    public static void main(String[] args) {
        launch();
    }
}