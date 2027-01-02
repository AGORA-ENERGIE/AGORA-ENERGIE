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
    exports fr.ensta.agoraenergie.model.interfaces;
    exports fr.ensta.agoraenergie.model.equipment;
    exports fr.ensta.agoraenergie.model.member;
    exports fr.ensta.agoraenergie.model.contract;
    exports fr.ensta.agoraenergie.model.network;
    exports fr.ensta.agoraenergie.model.market;
    exports fr.ensta.agoraenergie.model.exception;
    exports fr.ensta.agoraenergie.service;
    exports fr.ensta.agoraenergie.cli;
}
