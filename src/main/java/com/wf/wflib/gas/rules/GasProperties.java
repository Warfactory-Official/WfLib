package com.wf.wflib.gas.rules;

/** Gas tunables. Written by config and commands, read from any thread. */
public final class GasProperties {
    private static volatile int maxAmount = 1000;
    private static volatile int minAmount = 20;
    private static volatile float diffusionRate = 2.0F;
    private static volatile int dissipationRate = 2;
    private static volatile int tickInterval = 5;
    private static volatile float particleIntensity = 0.0F;
    private static volatile int drainSearchRange = 4;
    private static volatile boolean stratificationEnabled = true;
    private static volatile boolean evenSpreadEnabled = true;
    private static volatile boolean proportionalSpreadEnabled = true;
    private static volatile boolean mobEffectsEnabled = true;
    private static volatile float fogDistance = 32.0F;
    private static volatile float fogDistanceMin = 6.0F;
    private static volatile float fogDepthRange = 6.0F;
    private static volatile boolean fogDistanceEnabled = true;
    private static volatile boolean cameraEffectsEnabled = false;
    private static volatile boolean worldGenEnabled = true;
    private static volatile int worldGenMinAmount = 50000;
    private static volatile int worldGenMaxAmount = 150000;
    private static volatile int openPocketRarity = 32;
    private static volatile int sealedPocketRarity = 16;
    private static volatile int sealedRadiusMin = 3;
    private static volatile int sealedRadiusMax = 7;
    private static volatile int sealedPressureMin = 1000;
    private static volatile int sealedPressureMax = 5000;
    private static volatile int geodeMinAmount = 300000;
    private static volatile int geodeMaxAmount = 700000;
    private static volatile boolean emissionEnabled = true;
    private static volatile int emissionInterval = 100;
    private static volatile int emissionSamples = 8;
    private static volatile int chunkGasCap = 96000;
    private static volatile int autoIgnitionHeat = 500;
    private static volatile float daySwing = 7.0F;
    private static volatile float dayVariation = 5.0F;
    private static volatile float shadeCooling = 2.0F;
    private static volatile float windStrength = 1.0F;
    private static volatile float nauseaStrength = 0.35F;
    private static volatile float opacityScale = 1.0F;
    private static volatile int heatCoolingShift = 9;
    private static volatile int maxFeltHeat = 30;
    private static volatile int asphyxiaMinPercent = 70;
    private static volatile int nauseaMinPercent = 50;
    private static volatile int volatility = 1;
    private static volatile int explosionThreshold = 850;

    private GasProperties() {
    }

    public static int maxAmount() {
        return maxAmount;
    }

    public static void maxAmount(int value) {
        maxAmount = value;
    }

    public static int minAmount() {
        return minAmount;
    }

    public static void minAmount(int value) {
        minAmount = value;
    }

    public static float diffusionRate() {
        return diffusionRate;
    }

    public static void diffusionRate(float value) {
        diffusionRate = value;
    }

    public static int dissipationRate() {
        return dissipationRate;
    }

    public static void dissipationRate(int value) {
        dissipationRate = value;
    }

    public static int tickInterval() {
        return tickInterval;
    }

    public static void tickInterval(int value) {
        tickInterval = value;
    }

    public static float particleIntensity() {
        return particleIntensity;
    }

    public static void particleIntensity(float value) {
        particleIntensity = value;
    }

    public static int drainSearchRange() {
        return drainSearchRange;
    }

    public static void drainSearchRange(int value) {
        drainSearchRange = value;
    }

    public static boolean stratificationEnabled() {
        return stratificationEnabled;
    }

    public static void stratificationEnabled(boolean value) {
        stratificationEnabled = value;
    }

    public static boolean evenSpreadEnabled() {
        return evenSpreadEnabled;
    }

    public static void evenSpreadEnabled(boolean value) {
        evenSpreadEnabled = value;
    }

    public static boolean proportionalSpreadEnabled() {
        return proportionalSpreadEnabled;
    }

    public static void proportionalSpreadEnabled(boolean value) {
        proportionalSpreadEnabled = value;
    }

    public static boolean mobEffectsEnabled() {
        return mobEffectsEnabled;
    }

    public static void mobEffectsEnabled(boolean value) {
        mobEffectsEnabled = value;
    }

    public static float fogDistance() {
        return fogDistance;
    }

    public static void fogDistance(float value) {
        fogDistance = value;
    }

    public static float fogDistanceMin() {
        return fogDistanceMin;
    }

    public static void fogDistanceMin(float value) {
        fogDistanceMin = value;
    }

    public static float fogDepthRange() {
        return fogDepthRange;
    }

    public static void fogDepthRange(float value) {
        fogDepthRange = value;
    }

    public static boolean fogDistanceEnabled() {
        return fogDistanceEnabled;
    }

    public static void fogDistanceEnabled(boolean value) {
        fogDistanceEnabled = value;
    }

    public static boolean cameraEffectsEnabled() {
        return cameraEffectsEnabled;
    }

    public static void cameraEffectsEnabled(boolean value) {
        cameraEffectsEnabled = value;
    }

    public static boolean worldGenEnabled() {
        return worldGenEnabled;
    }

    public static void worldGenEnabled(boolean value) {
        worldGenEnabled = value;
    }

    public static int worldGenMinAmount() {
        return worldGenMinAmount;
    }

    public static void worldGenMinAmount(int value) {
        worldGenMinAmount = value;
    }

    public static int worldGenMaxAmount() {
        return worldGenMaxAmount;
    }

    public static void worldGenMaxAmount(int value) {
        worldGenMaxAmount = value;
    }

    public static int openPocketRarity() {
        return openPocketRarity;
    }

    public static void openPocketRarity(int value) {
        openPocketRarity = value;
    }

    public static int sealedPocketRarity() {
        return sealedPocketRarity;
    }

    public static void sealedPocketRarity(int value) {
        sealedPocketRarity = value;
    }

    public static int sealedRadiusMin() {
        return sealedRadiusMin;
    }

    public static void sealedRadiusMin(int value) {
        sealedRadiusMin = value;
    }

    public static int sealedRadiusMax() {
        return sealedRadiusMax;
    }

    public static void sealedRadiusMax(int value) {
        sealedRadiusMax = value;
    }

    public static int sealedPressureMin() {
        return sealedPressureMin;
    }

    public static void sealedPressureMin(int value) {
        sealedPressureMin = value;
    }

    public static int sealedPressureMax() {
        return sealedPressureMax;
    }

    public static void sealedPressureMax(int value) {
        sealedPressureMax = value;
    }

    public static int geodeMinAmount() {
        return geodeMinAmount;
    }

    public static void geodeMinAmount(int value) {
        geodeMinAmount = value;
    }

    public static int geodeMaxAmount() {
        return geodeMaxAmount;
    }

    public static void geodeMaxAmount(int value) {
        geodeMaxAmount = value;
    }

    public static boolean emissionEnabled() {
        return emissionEnabled;
    }

    public static void emissionEnabled(boolean value) {
        emissionEnabled = value;
    }

    public static int emissionInterval() {
        return emissionInterval;
    }

    public static void emissionInterval(int value) {
        emissionInterval = value;
    }

    public static int emissionSamples() {
        return emissionSamples;
    }

    public static void emissionSamples(int value) {
        emissionSamples = value;
    }

    public static int chunkGasCap() {
        return chunkGasCap;
    }

    public static void chunkGasCap(int value) {
        chunkGasCap = value;
    }

    public static int autoIgnitionHeat() {
        return autoIgnitionHeat;
    }

    public static void autoIgnitionHeat(int value) {
        autoIgnitionHeat = value;
    }

    public static float daySwing() {
        return daySwing;
    }

    public static void daySwing(float value) {
        daySwing = value;
    }

    public static float dayVariation() {
        return dayVariation;
    }

    public static void dayVariation(float value) {
        dayVariation = value;
    }

    public static float shadeCooling() {
        return shadeCooling;
    }

    public static void shadeCooling(float value) {
        shadeCooling = value;
    }

    public static float windStrength() {
        return windStrength;
    }

    public static void windStrength(float value) {
        windStrength = value;
    }

    public static float nauseaStrength() {
        return nauseaStrength;
    }

    public static void nauseaStrength(float value) {
        nauseaStrength = value;
    }

    public static float opacityScale() {
        return opacityScale;
    }

    public static void opacityScale(float value) {
        opacityScale = value;
    }

    public static int heatCoolingShift() {
        return heatCoolingShift;
    }

    public static void heatCoolingShift(int value) {
        heatCoolingShift = value;
    }

    public static int maxFeltHeat() {
        return maxFeltHeat;
    }

    public static void maxFeltHeat(int value) {
        maxFeltHeat = value;
    }

    public static int asphyxiaMinPercent() {
        return asphyxiaMinPercent;
    }

    public static void asphyxiaMinPercent(int value) {
        asphyxiaMinPercent = value;
    }

    public static int nauseaMinPercent() {
        return nauseaMinPercent;
    }

    public static void nauseaMinPercent(int value) {
        nauseaMinPercent = value;
    }

    public static int volatility() {
        return volatility;
    }

    public static void volatility(int value) {
        volatility = value;
    }

    public static int explosionThreshold() {
        return explosionThreshold;
    }

    public static void explosionThreshold(int value) {
        explosionThreshold = value;
    }
}
