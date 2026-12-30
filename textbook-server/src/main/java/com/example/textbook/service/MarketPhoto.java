package com.example.textbook.service;

import com.example.textbook.common.BizException;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.*;
import java.util.Base64;

/** 只接受小幅 JPEG 实拍。解码前查尺寸，重新编码去掉定位等元数据。 */
final class MarketPhoto {
    private static final String PREFIX = "data:image/jpeg;base64,";

    private MarketPhoto() {}

    static String normalize(String value) {
        if (value == null || value.isBlank()) return null;
        if (!value.startsWith(PREFIX)) throw new BizException("请使用 JPEG 实拍图");
        var reader = ImageIO.getImageReadersByFormatName("JPEG").next();
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(
                Base64.getDecoder().decode(value.substring(PREFIX.length()))))) {
            reader.setInput(input, true, true);
            if (reader.getWidth(0) > 1600 || reader.getHeight(0) > 1600) {
                throw new BizException("图片长边请控制在 1600 像素以内");
            }
            var bytes = new ByteArrayOutputStream();
            ImageIO.write(reader.read(0), "jpeg", bytes);
            return PREFIX + Base64.getEncoder().encodeToString(bytes.toByteArray());
        } catch (IOException | IllegalArgumentException ex) {
            throw new BizException("图片无法读取，请重新选择");
        } finally {
            reader.dispose();
        }
    }
}
