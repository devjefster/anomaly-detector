package com.cint.consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * AnomalyDetector.process(double) has no return value; it only prints its result. These tests
 * capture stdout and parse the printed line to recover the computed Z-score/anomaly flag.
 */
class AnomalyDetectorTest {

    private static final Pattern LOG_PATTERN = Pattern.compile("Status: (OK|ANOMALY DETECTED!).*Z-score: (\\S+)");

    private final ByteArrayOutputStream captured = new ByteArrayOutputStream();
    private PrintStream originalOut;

    @BeforeEach
    void redirectStdout() {
        originalOut = System.out;
        System.setOut(new PrintStream(captured, true, StandardCharsets.UTF_8));
    }

    @AfterEach
    void restoreStdout() {
        System.setOut(originalOut);
    }

    private record LoggedResult(boolean anomaly, double zScore) {}

    private LoggedResult processAndCapture(AnomalyDetector detector, double value) {
        captured.reset();
        detector.process(value);
        String line = captured.toString(StandardCharsets.UTF_8).trim();
        Matcher matcher = LOG_PATTERN.matcher(line);
        assertTrue(matcher.find(), "log line did not match expected format: " + line);

        boolean anomaly = matcher.group(1).equals("ANOMALY DETECTED!");
        String zScoreText = matcher.group(2);
        double zScore = zScoreText.equals("Infinity") ? Double.POSITIVE_INFINITY : Double.parseDouble(zScoreText);
        return new LoggedResult(anomaly, zScore);
    }

    @Test
    void warmUpPeriodAlwaysReportsOkWithZeroZScore() {
        AnomalyDetector detector = new AnomalyDetector(50, 3.0);

        LoggedResult first = processAndCapture(detector, 999.0); // window size 0 before this call
        assertFalse(first.anomaly());
        assertEquals(0.0, first.zScore());

        LoggedResult second = processAndCapture(detector, -999.0); // window size 1 before this call
        assertFalse(second.anomaly());
        assertEquals(0.0, second.zScore());
    }

    @Test
    void normalPointWithinThresholdIsOk() {
        AnomalyDetector detector = new AnomalyDetector(50, 3.0);
        for (double v : new double[] {48, 49, 50, 51, 52}) {
            processAndCapture(detector, v);
        }

        LoggedResult result = processAndCapture(detector, 50.0);
        assertFalse(result.anomaly());
        assertEquals(0.0, result.zScore(), 1e-9);
    }

    @Test
    void clearOutlierIsFlaggedAsAnomalyWithExpectedZScore() {
        AnomalyDetector detector = new AnomalyDetector(50, 3.0);
        for (double v : new double[] {48, 49, 50, 51, 52}) {
            processAndCapture(detector, v);
        }
        // window {48,49,50,51,52}: mean = 50, sample variance = 10/(5-1) = 2.5 -> stddev = sqrt(2.5)
        double mean = 50.0;
        double stdDev = Math.sqrt(2.5);
        double outlierValue = mean + 20.0; // ~12.6 sigma away, well past the threshold

        LoggedResult result = processAndCapture(detector, outlierValue);
        double expectedZScore = Math.abs(outlierValue - mean) / stdDev;

        assertTrue(result.anomaly());
        assertEquals(expectedZScore, result.zScore(), 0.01);
    }

    @Test
    void zeroVarianceWindowTreatsDifferingValueAsInfiniteAnomaly() {
        AnomalyDetector detector = new AnomalyDetector(50, 3.0);
        for (int i = 0; i < 5; i++) {
            processAndCapture(detector, 10.0);
        }

        LoggedResult differing = processAndCapture(detector, 11.0);
        assertTrue(differing.anomaly());
        assertEquals(Double.POSITIVE_INFINITY, differing.zScore());
    }

    @Test
    void zeroVarianceWindowTreatsMatchingValueAsOk() {
        // Independent detector/window from the test above: once a differing value is added to
        // a zero-variance window it changes the window's variance, so "matching value scores 0"
        // and "differing value scores Infinity" must be observed on two separate clean windows.
        AnomalyDetector detector = new AnomalyDetector(50, 3.0);
        for (int i = 0; i < 5; i++) {
            processAndCapture(detector, 10.0);
        }

        LoggedResult same = processAndCapture(detector, 10.0);
        assertFalse(same.anomaly());
        assertEquals(0.0, same.zScore());
    }

    @Test
    void zScoreExactlyAtThresholdIsNotAnomaly() {
        AnomalyDetector detector = new AnomalyDetector(50, 3.0);
        // window {0, 1, 2}: mean = 1.0, sample stddev = 1.0 -- both exact in floating point,
        // so the zScore computed below is exactly 3.0 with no rounding risk at the boundary.
        for (double v : new double[] {0, 1, 2}) {
            processAndCapture(detector, v);
        }

        LoggedResult result = processAndCapture(detector, 4.0);
        assertEquals(3.0, result.zScore(), 1e-9);
        assertFalse(result.anomaly(), "zScore exactly at threshold should not be flagged (strict >)");
    }
}
