package com.deepak.prreview.common;

public record ChangedFile(
        String path,
        String status,
        int additions,
        int deletions,
        String patch) {
}
