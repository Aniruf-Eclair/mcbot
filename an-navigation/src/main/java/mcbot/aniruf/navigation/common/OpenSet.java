package mcbot.aniruf.navigation.common;

import java.util.Arrays;
import mcbot.common.information.annotation.InfoMethod;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.MethodTag;
import mcbot.common.information.enums.ParamTag;

/** Indexed minimum heap. A lower cost updates a node in place, with no stale queue entries. */
final class OpenSet {
    private final int[] heap;
    private final int[] index;
    private final double[] score;
    private int size;

    OpenSet(@InfoParam(ParamTag.CAPACITY) int capacity) {
        heap = new int[capacity];
        index = new int[capacity];
        score = new double[capacity];
        Arrays.fill(index, -1);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    boolean isEmpty() { return size == 0; }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    void lower(int node, double value) {
        int i = index[node] < 0 ? size++ : index[node];
        score[node] = value;
        while (i > 0) {
            int parent = (i - 1) / 2;
            if (score[heap[parent]] <= value) break;
            put(i, heap[parent]);
            i = parent;
        }
        put(i, node);
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    int take() {
        int node = heap[0];
        index[node] = -1;
        int end = heap[--size];
        if (size == 0) return node;
        int i = 0;
        while (2 * i + 1 < size) {
            int child = 2 * i + 1;
            if (child + 1 < size && score[heap[child + 1]] < score[heap[child]]) child++;
            if (score[heap[child]] >= score[end]) break;
            put(i, heap[child]);
            i = child;
        }
        put(i, end);
        return node;
    }

    @InfoMethod({MethodTag.NAVIGATION, MethodTag.ASSESSMENT})
    private void put(int at, int node) {
        heap[at] = node;
        index[node] = at;
    }
}
