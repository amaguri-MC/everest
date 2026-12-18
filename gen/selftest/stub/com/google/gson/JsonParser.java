package com.google.gson;
public class JsonParser {
	public static JsonObject parseReader(java.io.Reader r) {
		JsonObject o = new JsonObject();
		try { StringBuilder sb = new StringBuilder(); int c; while ((c = r.read()) >= 0) sb.append((char) c); o.raw = sb.toString(); } catch (java.io.IOException e) { throw new RuntimeException(e); }
		return o;
	}
}
