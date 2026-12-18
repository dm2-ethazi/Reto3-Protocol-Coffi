package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.api.ApiException;
import com.dm2.anuario.desktop.log.RegistroCliente;
import javafx.concurrent.Task;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Llamadas HTTP en {@link Task} sobre un pool propio; el resultado vuelve con
 * {@code Platform.runLater}, como exige el contrato §6.2. La interfaz nunca se bloquea.
 */
public final class Async {

    /** Pool de 4 hilos daemon: no impide cerrar la aplicación y no bloquea el hilo de JavaFX. */
    private static final ExecutorService POOL = Executors.newFixedThreadPool(4, runnable -> {
        Thread thread = new Thread(runnable, "anuario-api");
        thread.setDaemon(true);
        return thread;
    });

    /** Utilidad estática: no se instancia. */
    private Async() {
    }

    /** Aviso de sesión caducada que conecta la aplicación; si es nulo, el 401 se trata como un error más. */
    private static volatile Consumer<ApiException> onSessionExpired;

    /**
     * Conecta el manejo de un 401 con la sesión abierta. Con él instalado, ese fallo ya no llega a
     * quien lanzó la llamada: la aplicación explica qué pasó y vuelve al inicio.
     *
     * @param handler recibe el error en el hilo de JavaFX; {@code null} lo desinstala
     */
    public static void setOnSessionExpired(Consumer<ApiException> handler) {
        onSessionExpired = handler;
    }

    /**
     * Ejecuta la llamada en el pool y entrega el resultado o el error ya en el hilo de JavaFX,
     * que es lo único que puede tocar los controles.
     *
     * @param work petición bloqueante (por ejemplo, una llamada a {@code ApiClient})
     * @param onSuccess se ejecuta en el hilo de la interfaz con el resultado
     * @param onFailure se ejecuta en el hilo de la interfaz con la excepción original
     */
    public static <T> Task<T> run(Callable<T> work, Consumer<T> onSuccess, Consumer<Throwable> onFailure) {
        Task<T> task = new Task<>() {
            /** Ejecuta la petición bloqueante en el hilo del pool. */
            @Override
            protected T call() throws Exception {
                return work.call();
            }
        };
        task.setOnSucceeded(event -> onSuccess.accept(task.getValue()));
        task.setOnFailed(event -> {
            Throwable error = task.getException();
            Consumer<ApiException> expired = onSessionExpired;
            if (error instanceof ApiException api && api.sesionCaducada() && expired != null) {
                expired.accept(api);
                return;
            }
            if (error instanceof ApiException api) {
                // Las de la API ya se registraron al recibirse; las del propio cliente son avisos.
                if (!api.registrada()) {
                    RegistroCliente.avisoCliente(api);
                }
            } else {
                RegistroCliente.errorAsync(error);
            }
            onFailure.accept(error);
        });
        POOL.execute(task);
        return task;
    }
}
