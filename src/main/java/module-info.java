module fr.ensta.agoraenergie {
    requires javafx.controls;
    requires javafx.fxml;
    requires javafx.web;

    requires org.controlsfx.controls;
    requires com.dlsc.formsfx;
    requires net.synedra.validatorfx;
    requires org.kordamp.ikonli.javafx;
    requires org.kordamp.bootstrapfx.core;
    requires eu.hansolo.tilesfx;

    opens fr.ensta.agoraenergie to javafx.fxml;
    exports fr.ensta.agoraenergie;

    // Module Energy Market : API publique (aucune dépendance JavaFX dans ces paquetages)
    exports fr.ensta.agoraenergie.market.service;
    exports fr.ensta.agoraenergie.market.dto;
    exports fr.ensta.agoraenergie.market.model;
    exports fr.ensta.agoraenergie.market.ports;
    exports fr.ensta.agoraenergie.market.pricing;
    exports fr.ensta.agoraenergie.market.exception;
    exports fr.ensta.agoraenergie.market.core;
    exports fr.ensta.agoraenergie.market.persistence;
    exports fr.ensta.agoraenergie.integration.adapters;
}