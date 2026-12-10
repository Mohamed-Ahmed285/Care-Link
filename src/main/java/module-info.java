module com.example.carelink {
    requires javafx.controls;
    requires javafx.fxml;


    opens com.example.carelink to javafx.fxml;
    exports com.example.carelink;
}