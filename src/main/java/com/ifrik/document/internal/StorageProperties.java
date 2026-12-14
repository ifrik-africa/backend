package com.ifrik.document.internal;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

@ConfigurationProperties("ifrik.storage")
record StorageProperties(@DefaultValue("./data/files") String dir, @DefaultValue("5MB") DataSize maxFileSize) {
}
