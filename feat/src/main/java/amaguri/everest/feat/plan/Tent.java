package amaguri.everest.feat.plan;

/** 配置したテント 1 張り（検査用）。cells は {x,z}。 */
public record Tent(String campId, int baseY, boolean alongX, int width, int length, String color, int[][] cells) {}
