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

    // Core domain model, equipment hierarchy, simulation & CLI
    exports fr.ensta.agoraenergie.model.interfaces;
    exports fr.ensta.agoraenergie.model.equipment;
    exports fr.ensta.agoraenergie.model.member;
    exports fr.ensta.agoraenergie.model.contract;
    exports fr.ensta.agoraenergie.model.network;
    exports fr.ensta.agoraenergie.model.market;
    exports fr.ensta.agoraenergie.model.exception;
    exports fr.ensta.agoraenergie.service;
    exports fr.ensta.agoraenergie.cli;

    // Energy Market module & hexagonal integration adapters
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
