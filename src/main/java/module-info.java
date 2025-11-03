module com.ijse.gdse73.interactivewhiteboard {
    requires javafx.controls;
    requires javafx.fxml;


    opens com.ijse.gdse73.interactivewhiteboard to javafx.fxml;
    exports com.ijse.gdse73.interactivewhiteboard;
}