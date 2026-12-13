package com.adsync.content.application;

import com.adsync.content.domain.MediaAsset.Metadata;
import com.adsync.content.domain.MediaFormat;
import java.nio.file.Path;

public interface MediaProcessor {
  Metadata process(MediaFormat format, Path source, Path thumbnail);
}
