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
