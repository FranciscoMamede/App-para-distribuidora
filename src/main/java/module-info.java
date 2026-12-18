module com.mycompany.appfilomena {
    requires javafx.controls;
    requires javafx.fxml;
    requires java.sql;

    opens com.mycompany.appfilomena to javafx.fxml;
    opens com.mycompany.appfilomena.controller to javafx.fxml;
    
    exports com.mycompany.appfilomena;
    exports com.mycompany.appfilomena.controller;
    exports com.mycompany.appfilomena.database;
    exports com.mycompany.appfilomena.model;
}