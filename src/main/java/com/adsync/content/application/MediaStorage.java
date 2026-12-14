package com.adsync.content.application;

import java.nio.file.Path;
import java.time.Duration;

public interface MediaStorage {
  void put(String key, Path file, String mimeType);

  void delete(String key);

  String presignDownload(String key, Duration lifetime);
}
