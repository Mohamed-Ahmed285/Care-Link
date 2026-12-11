package com.example.carelink;
import com.example.carelink.database.DatabaseInitializer;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.stage.Stage;
import java.io.IOException;

public class
HelloApplication extends Application {
    @Override
    public void start(Stage stage) throws IOException {
        // Initialize the database
        DatabaseInitializer.initialize();
        // The composition root builds every service once and creates the controllers.
        AppContext context = new AppContext();
        FXMLLoader fxmlLoader = context.viewLoader().loader("/com/example/carelink/login-view.fxml");
        Scene scene = new Scene(fxmlLoader.load());
        stage.setTitle("CareLink - Login");
        stage.setScene(scene);
        stage.setResizable(true);
        stage.centerOnScreen();
        stage.show();
    }

    public static void main(String[] args) {
        launch();
    }
}
