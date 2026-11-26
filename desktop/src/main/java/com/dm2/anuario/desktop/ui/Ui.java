package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.api.ApiException;
import com.dm2.anuario.desktop.i18n.I18n;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Window;

import java.io.File;
import java.nio.file.Files;
import java.util.List;
import java.util.Optional;

/** Utilidades de presentación: errores por {@code code}, confirmaciones y descargas. */
public final class Ui {

    private Ui() {
    }

    public static void error(I18n i18n, Window owner, Throwable throwable) {
        String title = i18n.t("error.title");
        String header;
        StringBuilder detail = new StringBuilder();

        if (throwable instanceof ApiException api) {
            header = i18n.error(api.code());
            detail.append(api.getMessage() == null ? "" : api.getMessage());
            detail.append("\n\n").append(i18n.t("error.code")).append(": ").append(api.code());
            if (api.status() > 0) {
                detail.append(" · HTTP ").append(api.status());
            }
            if (api.requestId() != null && !api.requestId().isBlank()) {
                detail.append('\n').append(i18n.t("error.requestId")).append(": ").append(api.requestId());
            }
            if ("UNAUTHORIZED".equals(api.code())) {
                detail.append("\n\n").append(i18n.t("error.unauthorizedHint"));
            }
            if ("NETWORK_ERROR".equals(api.code())) {
                detail.append("\n\n").append(i18n.t("error.networkHint"));
            }
        } else {
            header = i18n.t("error.UNKNOWN");
            detail.append(throwable.getMessage() == null ? throwable.toString() : throwable.getMessage());
        }

        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.initOwner(owner);
        alert.setTitle(title);
        alert.setHeaderText(header);
        alert.setContentText(detail.toString());
        alert.getDialogPane().setMinWidth(520);
        alert.showAndWait();
    }

    public static void info(I18n i18n, Window owner, String header, String content) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.initOwner(owner);
        alert.setTitle(i18n.t("app.shortTitle"));
        alert.setHeaderText(header);
        alert.setContentText(content);
        alert.showAndWait();
    }

    public static boolean confirm(I18n i18n, Window owner, String header, String content) {
        ButtonType delete = new ButtonType(i18n.t("action.confirm"), ButtonType.OK.getButtonData());
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, content, delete, ButtonType.CANCEL);
        alert.initOwner(owner);
        alert.setTitle(i18n.t("confirm.title"));
        alert.setHeaderText(header);
        alert.getDialogPane().setMinWidth(480);
        return alert.showAndWait().filter(delete::equals).isPresent();
    }

    public static Optional<String> multilineInput(I18n i18n, Window owner, String header, String current) {
        Dialog<String> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle(i18n.t("resena.title"));
        dialog.setHeaderText(header);
        TextArea area = new TextArea(current == null ? "" : current);
        area.setPrefRowCount(8);
        area.setWrapText(true);
        area.setAccessibleText(header);
        dialog.getDialogPane().setContent(new VBox(8, new Label(i18n.t("resena.hint")), area));
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        dialog.setResultConverter(button -> button == ButtonType.OK ? area.getText() : null);
        return dialog.showAndWait();
    }

    public static void saveFile(I18n i18n, Window owner, String suggestedName, byte[] content) {
        FileChooser chooser = new FileChooser();
        chooser.setInitialFileName(suggestedName);
        File file = chooser.showSaveDialog(owner);
        if (file == null) {
            return;
        }
        try {
            Files.write(file.toPath(), content);
        } catch (Exception exception) {
            error(i18n, owner, exception);
        }
    }

    public static String orDash(String value) {
        return value == null || value.isBlank() ? "—" : value;
    }

    public static String list(List<String> values) {
        return values == null || values.isEmpty() ? "—" : String.join(", ", values);
    }
}
