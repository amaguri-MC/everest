package amaguri.everest.feat.plan;

import java.util.List;

/** 立て看板の位置（板ブロックは x,y,z）と文字。 */
public record SignPlan(int x, int y, int z, List<String> lines) {}
