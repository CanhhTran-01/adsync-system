package com.adsync.content.application;

import java.nio.file.Path;

public interface MediaStorage {
  void put(String key, Path file, String mimeType);

  void delete(String key);
}
