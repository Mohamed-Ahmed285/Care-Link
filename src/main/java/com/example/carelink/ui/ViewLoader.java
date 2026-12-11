package com.example.carelink.ui;

import javafx.fxml.FXMLLoader;
import javafx.util.Callback;

import java.net.URL;

/**
 * Creates FXMLLoaders whose controllers are built by the application's composition root
 * (see AppContext), so controllers receive their services through their constructors
 * instead of creating them themselves.
 */
public class ViewLoader {

    private final Callback<Class<?>, Object> controllerFactory;

    public ViewLoader(Callback<Class<?>, Object> controllerFactory) {
        this.controllerFactory = controllerFactory;
    }

    /** @param resource absolute classpath location, e.g. "/com/example/carelink/login-view.fxml" */
    public FXMLLoader loader(String resource) {
        URL url = ViewLoader.class.getResource(resource);
        if (url == null) {
            throw new IllegalArgumentException("View not found: " + resource);
        }
        FXMLLoader loader = new FXMLLoader(url);
        loader.setControllerFactory(controllerFactory);
        return loader;
    }
}
