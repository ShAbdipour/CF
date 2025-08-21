module com.creditfraudee {
    requires javafx.controls;
    requires javafx.fxml;
    requires java.sql;
    requires com.zaxxer.hikari;
    requires org.apache.poi.poi;
    requires org.apache.poi.ooxml;
    requires org.slf4j;
    requires jjwt.api;
    requires jjwt.impl;
    requires jjwt.jackson;
    requires org.bouncycastle.provider;
    requires spring.security.crypto;


    opens com.creditfraudee.controllers to javafx.fxml;
    exports com.creditfraudee;
}