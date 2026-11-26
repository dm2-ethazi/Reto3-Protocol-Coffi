package com.dm2.anuario.desktop.ui;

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

    private static final ExecutorService POOL = Executors.newFixedThreadPool(4, runnable -> {
        Thread thread = new Thread(runnable, "anuario-api");
        thread.setDaemon(true);
        return thread;
    });

    private Async() {
    }

    public static <T> void run(Callable<T> work, Consumer<T> onSuccess, Consumer<Throwable> onFailure) {
        Task<T> task = new Task<>() {
            @Override
            protected T call() throws Exception {
                return work.call();
            }
        };
        task.setOnSucceeded(event -> onSuccess.accept(task.getValue()));
        task.setOnFailed(event -> onFailure.accept(task.getException()));
        POOL.execute(task);
    }
}
