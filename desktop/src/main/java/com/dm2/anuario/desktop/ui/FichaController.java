package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.model.Character;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;

import java.io.ByteArrayInputStream;

/** Ficha completa del personaje, servida por la API al abrirla (§6.2). */
public final class FichaController extends BaseController implements RoutedScreen, Refreshable {

    @FXML private Label nameLabel;
    @FXML private Label houseLabel;
    @FXML private Label roleLabel;
    @FXML private Label vitalLabel;
    @FXML private Label speciesValue;
    @FXML private Label genderValue;
    @FXML private Label patronusValue;
    @FXML private Label wandValue;
    @FXML private Label aliasValue;
    @FXML private Label locationValue;
    @FXML private Label mediaValue;
    @FXML private Label updatedValue;
    @FXML private Label sourceValue;
    @FXML private Label birthValue;
    @FXML private Label deathValue;
    @FXML private Label familyValue;
    @FXML private Label jobsValue;
    @FXML private Label titlesValue;
    @FXML private Label reviewTitle;
    @FXML private Label editHint;
    @FXML private ImageView portrait;
    @FXML private StackPane portraitFrame;
    @FXML private TextArea reviewArea;
    @FXML private Button editButton;
    @FXML private Button reviewButton;
    @FXML private Button backButton;
    @FXML private Button refreshButton;

    /** Ficha que se está mostrando; {@code null} mientras no llega del servidor. */
    private Character character;

    @FXML
    /** Prepara iconos y textos accesibles; los datos se piden en {@link #onShown}. */
    private void initialize() {
        Ui.icon(editButton, "edit");
        Ui.icon(reviewButton, "comment");
        Ui.icon(refreshButton, "refresh");
        Ui.icon(backButton, "back");
        Ui.tooltip(editButton, i18n, "tip.edit");
        Ui.tooltip(reviewButton, i18n, "tip.review");
        Ui.tooltip(refreshButton, i18n, "tip.refresh");
        Ui.tooltip(backButton, i18n, "tip.back");
        Ui.accessible(editButton, i18n.t("action.edit") + " (Ctrl+E)");
        Ui.accessible(reviewButton, i18n.t("ficha.editReview"));
        reviewArea.setAccessibleText(i18n.t("ficha.review"));
        portrait.setAccessibleText(i18n.t("ficha.portraitA11y"));
    }

    @Override
    /** Abre la ficha del slug de la ruta; sin slug (o inválido) vuelve atrás. */
    public void onShown(Route route) {
        if (route.slug() == null || route.slug().isBlank()) {
            nav.back();
            return;
        }
        reviewButton.setDisable(true);
        editButton.setDisable(true);
        load(route.slug());
    }

    @Override
    /** F5 vuelve a pedir la ficha del personaje que ya está en pantalla. */
    public void refresh() {
        if (character != null) {
            load(character.slug);
        }
    }

    /** Pide la ficha y desactiva las acciones hasta tener los datos. */
    private void load(String slug) {
        reviewButton.setDisable(true);
        editButton.setDisable(true);
        Async.run(() -> api.character(slug), this::bind, error -> Ui.error(i18n, window(), error));
    }

    /** Vuelca la ficha en las etiquetas y marca los campos editados a mano (§4.2.2). */
    private void bind(Character value) {
        character = value;
        nameLabel.setText(Ui.orDash(value.nombre));
        houseLabel.setText(i18n.house(value.casa));
        styleHouse(value.casa);
        roleLabel.setText(Ui.orDash(value.rol));
        vitalLabel.setText(value.vivo == null ? i18n.t("ficha.unknown")
                : i18n.t(value.vivo ? "ficha.alive" : "ficha.dead"));

        speciesValue.setText(marked(value.especie, value.editado("especie")));
        genderValue.setText(marked(value.genero, value.editado("genero")));
        patronusValue.setText(marked(value.patronus, value.editado("patronus")));
        wandValue.setText(marked(value.varitaTexto(), value.editado("varita")));
        aliasValue.setText(marked(Ui.list(value.alias), value.editado("alias")));
        locationValue.setText(location(value));
        mediaValue.setText(media(value));
        updatedValue.setText(Ui.orDash(value.actualizadoEn));
        sourceValue.setText(Ui.orDash(value.potterdbId));
        birthValue.setText(Ui.orDash(value.nacimiento));
        deathValue.setText(Ui.orDash(value.muerte));
        familyValue.setText(Ui.list(value.familia));
        jobsValue.setText(Ui.list(value.puestos));
        titlesValue.setText(Ui.list(value.titulos));
        reviewArea.setText(value.resena == null || value.resena.isBlank()
                ? i18n.t("ficha.noReview") : value.resena);

        reviewButton.setDisable(false);
        editButton.setDisable(false);
        loadPortrait(value);
    }

    /** Retrato desde la API; si no hay o no se puede leer, el marco desaparece. */
    private void loadPortrait(Character value) {
        portrait.setImage(null);
        boolean hasPortrait = value.retratoRef != null && !value.retratoRef.isBlank();
        showPortrait(hasPortrait);
        if (!hasPortrait) {
            return;
        }
        Async.run(() -> api.media(value.slug, "retrato"),
                bytes -> {
                    Image image = new Image(new ByteArrayInputStream(bytes));
                    if (image.isError()) {
                        showPortrait(false);
                    } else {
                        portrait.setImage(image);
                    }
                },
                error -> showPortrait(false));
    }

    /** El marco y la imagen se ocultan juntos para no dejar un recuadro vacío en la ficha. */
    private void showPortrait(boolean visible) {
        portrait.setVisible(visible);
        portraitFrame.setVisible(visible);
        portraitFrame.setManaged(visible);
    }

    /** Lugar y coordenadas en una línea; sin punto, raya. */
    private String location(Character value) {
        if (!value.tieneUbicacion()) {
            return "—";
        }
        String place = value.nombreLugar == null || value.nombreLugar.isBlank()
                ? i18n.t("ficha.noPlace") : value.nombreLugar;
        return place + " · " + value.latitud + ", " + value.longitud;
    }

    /** Resumen de medios: referencia del retrato, del vídeo y su duración. */
    private String media(Character value) {
        StringBuilder builder = new StringBuilder();
        builder.append(i18n.t("ficha.portrait")).append(": ")
                .append(value.retratoRef == null ? "—" : value.retratoRef);
        builder.append(" · ").append(i18n.t("ficha.video")).append(": ")
                .append(value.videoRef == null ? "—" : value.videoRef);
        if (value.videoDuracionS != null) {
            builder.append(" (").append(value.videoDuracionS).append(" s)");
        }
        return builder.toString();
    }

    /** Añade la marca de «editado a mano» para que se vea qué no viene de la fuente. */
    private String marked(String value, boolean edited) {
        String text = Ui.orDash(value);
        return edited ? text + "  ✎ " + i18n.t("ficha.edited") : text;
    }

    /** Colorea la etiqueta de casa con la clase CSS de esa casa. */
    private void styleHouse(String house) {
        houseLabel.getStyleClass().removeIf(style -> style.startsWith("house-"));
        houseLabel.getStyleClass().add("house-tag");
        if (house != null && !house.isBlank()) {
            houseLabel.getStyleClass().add("house-" + house.toLowerCase());
        }
    }

    /** Abrir el editor; también se invoca con Ctrl+E desde el shell. */
    @FXML
    public void editCharacter() {
        if (character != null) {
            nav.showEditor(character.copy());
        }
    }

    @FXML
    /** La reseña es el único campo escribible de la capa documental: se guarda por la ruta XML. */
    private void editReview() {
        if (character == null) {
            return;
        }
        Ui.multilineInput(i18n, window(), i18n.t("resena.header", character.nombre), character.resena)
                .ifPresent(text -> Async.run(() -> api.updateResena(character.slug, text), updated -> {
                    character.resena = text;
                    reviewArea.setText(text);
                    Ui.info(i18n, window(), i18n.t("resena.savedHeader"), i18n.t("resena.savedBody"));
                }, error -> Ui.error(i18n, window(), error)));
    }

    @FXML
    /** Volver a la pantalla anterior del historial. */
    private void goBack() {
        nav.back();
    }

    /** Ventana de la ficha, dueña de los diálogos. */
    private javafx.stage.Window window() {
        return nameLabel.getScene() == null ? null : nameLabel.getScene().getWindow();
    }

}
