package com.fintrack.api.service.ai;

import com.fintrack.api.exception.AppException;
import com.fintrack.api.repository.AiUsageRepository;

import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.context.annotation.Profile;

@Service
@Profile("!test")
public class AiUsageService {

    private static final Logger LOGGER =
        LoggerFactory.getLogger(AiUsageService.class);

    public enum Feature {
        VOICE,
        OCR,
        CHAT
    }

    public enum Outcome {
        SUCCESS,
        NO_RESULT,
        ERROR
    }

    private final AiUsageRepository repository;

    public AiUsageService(AiUsageRepository repository) {
        this.repository = repository;
    }

    public <T> T track(
            Feature feature,
            Supplier<T> operation,
            Predicate<T> hasResult) {

        long started = System.nanoTime();

        T response;

        try {
            response = operation.get();

        } catch (AppException exception) {

            if (exception.getStatus().is5xxServerError()) {
                record(feature, Outcome.ERROR, started);
            }

            throw exception;

        } catch (RuntimeException exception) {

            record(feature, Outcome.ERROR, started);
            throw exception;
        }

        Outcome outcome = hasResult.test(response)
            ? Outcome.SUCCESS
            : Outcome.NO_RESULT;

        record(feature, outcome, started);

        return response;
    }

    private void record(
            Feature feature,
            Outcome outcome,
            long started) {

        long latencyMs = TimeUnit.NANOSECONDS.toMillis(
            System.nanoTime() - started
        );

        try {

            repository.record(
                feature.name(),
                outcome.name(),
                latencyMs
            );

        } catch (RuntimeException exception) {

            LOGGER.warn(
                "Unable to record AI usage: feature={}, outcome={}",
                feature,
                outcome
            );
        }
    }
}