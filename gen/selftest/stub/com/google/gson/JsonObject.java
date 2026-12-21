package com.google.gson;
public class JsonObject {
	public String raw = "";
	public JsonObject getAsJsonObject() { return this; }
	private java.util.regex.Matcher m(String k) { java.util.regex.Matcher x = java.util.regex.Pattern.compile("\"" + k + "\"\\s*:\\s*(-?\\d+)").matcher(raw); return x.find() ? x : null; }
	public boolean has(String k) { return m(k) != null; }
	public JsonObject get(String k) { JsonObject o = new JsonObject(); o.raw = m(k).group(1); return o; }
	public int getAsInt() { return Integer.parseInt(raw.trim()); }
}
