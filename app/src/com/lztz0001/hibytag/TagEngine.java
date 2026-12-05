package com.lztz0001.hibytag;

import org.jaudiotagger.audio.AudioFile;
import org.jaudiotagger.audio.AudioFileIO;
import org.jaudiotagger.tag.FieldKey;
import org.jaudiotagger.tag.Tag;
import org.jaudiotagger.tag.id3.AbstractID3v2Tag;
import org.jaudiotagger.tag.id3.ID3v24Tag;
import org.jaudiotagger.tag.wav.WavTag;

import org.json.JSONObject;

import java.io.File;
import java.util.Locale;

/** 通过 jaudiotagger 读取 / 内嵌标签，避免依赖 java.awt，兼容 Android。 */
public final class TagEngine {
    private static final String[] SUPPORTED = {
        ".mp3", ".flac", ".m4a", ".m4b", ".mp4", ".wav", ".ogg", ".oga", ".ape", ".wma", ".aif", ".aiff"
    };

    private TagEngine() {}

    static boolean supported(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        for (String ext : SUPPORTED) if (lower.endsWith(ext)) return true;
        return false;
    }

    private static String first(Tag tag, FieldKey key) {
        try {
            String v = tag.getFirst(key);
            return v == null ? "" : v;
        } catch (Exception e) {
            return "";
        }
    }

    static void inspect(File file, JSONObject track) {
        try {
            AudioFile af = AudioFileIO.read(file);
            Tag tag = af.getTag();
            if (tag != null) {
                String title = first(tag, FieldKey.TITLE);
                String artist = first(tag, FieldKey.ARTIST);
                String album = first(tag, FieldKey.ALBUM);
                if (!title.isEmpty()) track.put("title", title);
                if (!artist.isEmpty()) track.put("artist", artist);
                if (!album.isEmpty()) track.put("album", album);
                try {
                    track.put("originalLyrics", tag.hasField(FieldKey.LYRICS) || !first(tag, FieldKey.LYRICS).isEmpty());
                } catch (Exception e) {
                    track.put("originalLyrics", false);
                }
                try {
                    track.put("originalCover", tag.getFirstArtwork() != null);
                } catch (Throwable e) {
                    track.put("originalCover", false);
                }
            }
            if (af.getAudioHeader() != null) {
                track.put("duration", Math.max(0, af.getAudioHeader().getTrackLength()));
            }
        } catch (Exception ignored) {
        }
    }

    /** 写入本地临时文件；cover 为 null 表示不改封面，lyrics 为 null 表示不改歌词。 */
    static void write(File file, byte[] cover, String lyrics) throws Exception {
        AudioFile af = AudioFileIO.read(file);
        Tag tag = af.getTagOrCreateAndSetDefault();

        // WAV 的 Info 标签不支持歌词，改用其内嵌的 ID3 标签对象直接写入，
        // 绕过 WavTag 的 getActiveTag() 委托（默认会指向不支持歌词的 Info 标签）。
        Tag target = tag;
        if (tag instanceof WavTag) {
            WavTag wt = (WavTag) tag;
            AbstractID3v2Tag id3 = wt.getID3Tag();
            if (id3 == null) {
                id3 = new ID3v24Tag();
                wt.setID3Tag(id3);
            }
            target = id3;
        }

        if (lyrics != null) {
            target.setField(FieldKey.LYRICS, lyrics);
        }
        if (cover != null) {
            // 用自定义封面对象，setImageFromData() 不触发桌面 javax.imageio
            AndroidBitmapArtwork art = new AndroidBitmapArtwork();
            art.setBinaryData(cover);
            art.setMimeType("image/jpeg");
            art.setPictureType(3);
            art.setDescription("");
            try {
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                android.graphics.BitmapFactory.decodeByteArray(cover, 0, cover.length, o);
                if (o.outWidth > 0) { art.setWidth(o.outWidth); art.setHeight(o.outHeight); }
            } catch (Throwable ignored) {
            }
            try {
                target.deleteArtworkField();
            } catch (Throwable ignored) {
            }
            target.setField(art);
        }
        af.commit();
    }
}
