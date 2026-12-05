package com.lztz0001.hibytag;

import org.jaudiotagger.tag.images.Artwork;

import java.io.File;
import java.io.IOException;

/**
 * 供 Android 使用的封面对象：直接携带已编码好的 JPEG 字节，
 * setImageFromData() 返回 true 且不做任何桌面 ImageIO / AWT 操作，
 * 这样 jaudiotagger 写 FLAC / ID3 时都不会触发 javax.imageio。
 * 宽高由调用方用 BitmapFactory 预先填好。
 */
public final class AndroidBitmapArtwork implements Artwork {
    private byte[] binaryData;
    private String mimeType = "image/jpeg";
    private String description = "";
    private boolean linked;
    private String imageUrl = "";
    private int pictureType = 3;
    private int width;
    private int height;

    public byte[] getBinaryData() { return binaryData; }
    public void setBinaryData(byte[] binaryData) { this.binaryData = binaryData; }
    public String getMimeType() { return mimeType; }
    public void setMimeType(String mimeType) { this.mimeType = mimeType; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public boolean isLinked() { return linked; }
    public void setLinked(boolean linked) { this.linked = linked; }
    public String getImageUrl() { return imageUrl; }
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }
    public int getPictureType() { return pictureType; }
    public void setPictureType(int pictureType) { this.pictureType = pictureType; }
    public int getWidth() { return width; }
    public void setWidth(int width) { this.width = width; }
    public int getHeight() { return height; }
    public void setHeight(int height) { this.height = height; }

    /** 不做实际解码，宽高已在外部设置好，直接返回 true 让 jaudiotagger 继续。 */
    public boolean setImageFromData() { return binaryData != null && binaryData.length > 0; }

    /** Android 上不提供 AWT Image 对象。 */
    public Object getImage() throws IOException {
        throw new IOException("getImage not supported on Android");
    }

    public void setFromFile(File file) throws IOException {
        throw new IOException("setFromFile not supported on Android");
    }

    public void setFromMetadataBlockDataPicture(
            org.jaudiotagger.audio.flac.metadatablock.MetadataBlockDataPicture picture) {
        this.binaryData = picture.getImageData();
        this.mimeType = picture.getMimeType();
        this.description = picture.getDescription();
        this.pictureType = picture.getPictureType();
        this.width = picture.getWidth();
        this.height = picture.getHeight();
    }
}
