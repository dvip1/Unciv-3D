package com.badlogic.gdx.backends.lwjgl3;

import java.nio.Buffer;

/**
 * Counts what is to be drawn without drawing it, so what remains is the time a frame takes to prepare.
 * In this package as the class it extends is only visible here.
 */
public class CountingGL30 extends Lwjgl3GL30 {
    public int draws;
    public long triangles;
    public long bytes;

    private void count(int indices, int instances) {
        draws++;
        triangles += (long) indices / 3 * instances;
    }

    @Override public void glDrawArrays(int mode, int first, int count) { count(count, 1); }
    @Override public void glDrawElements(int mode, int count, int type, Buffer indices) { count(count, 1); }
    @Override public void glDrawElements(int mode, int count, int type, int indices) { count(count, 1); }
    @Override public void glDrawRangeElements(int mode, int start, int end, int count, int type, Buffer indices) { count(count, 1); }
    @Override public void glDrawRangeElements(int mode, int start, int end, int count, int type, int offset) { count(count, 1); }
    @Override public void glDrawArraysInstanced(int mode, int first, int count, int instances) { count(count, instances); }
    @Override public void glDrawElementsInstanced(int mode, int count, int type, int offset, int instances) { count(count, instances); }
    @Override public void glClear(int mask) { }
    @Override public void glBlitFramebuffer(int x0, int y0, int x1, int y1, int toX0, int toY0, int toX1, int toY1, int mask, int filter) { }
    @Override public void glBufferData(int target, int size, Buffer data, int usage) { bytes += size; super.glBufferData(target, size, data, usage); }
    @Override public void glBufferSubData(int target, int offset, int size, Buffer data) { bytes += size; super.glBufferSubData(target, offset, size, data); }
}
