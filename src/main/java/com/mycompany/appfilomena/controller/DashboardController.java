package com.mycompany.appfilomena.controller;

import com.mycompany.appfilomena.database.Estoque;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import javafx.animation.*;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.util.Duration;

public class DashboardController {
    @FXML private Label dia,semana,compras,mes,data;
    private final Timeline relogio=new Timeline(new KeyFrame(Duration.seconds(30),e->atualizar()));

    @FXML private void initialize() {
        atualizar();
        relogio.setCycleCount(Animation.INDEFINITE);
        data.sceneProperty().addListener((obs,antes,agora)->{
            if (agora==null) relogio.stop();
            else relogio.play();
        });
    }

    private void atualizar() {
        LocalDate hoje=LocalDate.now();
        data.setText(hoje.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")));
        try {
            long[] valores=Estoque.indicadores(hoje);
            NumberFormat real=NumberFormat.getCurrencyInstance(new Locale("pt","BR"));
            dia.setText(real.format(valores[0]/100.0));
            semana.setText(real.format(valores[1]/100.0));
            compras.setText(real.format(valores[2]/100.0));
            mes.setText(real.format(valores[3]/100.0));
        } catch (Exception e) {
            relogio.stop();
            TelaInicialController.erro(e);
        }
    }
}
