module com.example.carelink {
    requires javafx.controls;
    requires javafx.fxml;
    requires javafx.graphics;
    requires java.sql;

    opens com.example.carelink to javafx.fxml;
    opens com.example.carelink.controller to javafx.fxml;
    opens com.example.carelink.database to javafx.fxml;

    exports com.example.carelink;
    exports com.example.carelink.database;
}