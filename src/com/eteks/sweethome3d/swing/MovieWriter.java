package com.eteks.sweethome3d.swing;

import java.awt.image.BufferedImage;
import java.io.*;
import javax.imageio.*;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/** Streams one independently decodable JPEG per QuickTime chunk, with 64-bit offsets. */
final class MovieWriter implements Closeable {
  private final RandomAccessFile out;
  private final int width, height, fps;
  private final long[] offsets;
  private final int[] sizes;
  private final ImageWriter writer;
  private int count;
  private long media;

  MovieWriter(File file, int width, int height, int fps, int frames) throws IOException {
    this.width = width;
    this.height = height;
    this.fps = fps;
    this.offsets = new long[frames];
    this.sizes = new int[frames];
    this.writer = ImageIO.getImageWritersByFormatName("JPEG").next();
    this.out = new RandomAccessFile(file, "rw");
    try {
      out.setLength(0);
      atom("ftyp", () -> { tag("qt  "); integer(0); tag("qt  "); });
      media = out.getFilePointer();
      integer(1);
      tag("mdat");
      out.writeLong(0);
    } catch (IOException ex) {
      close();
      throw ex;
    }
  }

  void append(BufferedImage frame) throws IOException {
    if (count >= sizes.length || frame.getWidth() != width || frame.getHeight() != height)
      throw new IOException("Unexpected movie frame");
    long start = out.getFilePointer();
    try (var stream = new MemoryCacheImageOutputStream(new OutputStream() {
      public void write(int b) throws IOException { out.write(b); }
      public void write(byte[] b, int off, int len) throws IOException { out.write(b, off, len); }
    })) {
      writer.setOutput(stream);
      ImageWriteParam params = writer.getDefaultWriteParam();
      params.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
      params.setCompressionQuality(.95f);
      writer.write(null, new IIOImage(frame, null, null), params);
    } finally {
      writer.reset();
    }
    offsets[count] = start;
    sizes[count] = Math.toIntExact(out.getFilePointer() - start);
    if (sizes[count] < 4) throw new IOException("Empty JPEG frame");
    count++;
  }

  void finish() throws IOException {
    if (count != sizes.length || count == 0) throw new IOException("Incomplete movie");
    long end = out.getFilePointer();
    out.seek(media + 8);
    out.writeLong(end - media);
    out.seek(end);
    atom("moov", () -> {
      atom("mvhd", () -> {
        integer(0, 0, 0, fps, count, 65536);
        out.writeShort(256);
        zeros(10);
        matrix();
        zeros(24);
        integer(2);
      });
      atom("trak", () -> {
        atom("tkhd", () -> {
          integer(7, 0, 0, 1, 0, count);
          zeros(16);
          matrix();
          integer(width << 16, height << 16);
        });
        atom("mdia", () -> {
          atom("mdhd", () -> integer(0, 0, 0, fps, count, 0));
          atom("hdlr", () -> {
            integer(0);
            tag("mhlr"); tag("vide");
            zeros(13);
          });
          atom("minf", () -> {
            atom("vmhd", () -> integer(1, 0, 0));
            atom("hdlr", () -> {
              integer(0);
              tag("dhlr"); tag("alis");
              zeros(13);
            });
            atom("dinf", () -> atom("dref", () -> {
              integer(0, 1);
              atom("alis", () -> integer(1));
            }));
            atom("stbl", this::sampleTable);
          });
        });
      });
    });
    out.getFD().sync();
  }

  private void sampleTable() throws IOException {
    atom("stsd", () -> {
      integer(0, 1);
      atom("jpeg", () -> {
        zeros(6);
        out.writeShort(1);
        integer(0, 0, 0, 1024);
        out.writeShort(width);
        out.writeShort(height);
        integer(72 << 16, 72 << 16, 0);
        out.writeShort(1);
        out.writeByte(4);
        tag("JPEG");
        zeros(27);
        out.writeShort(24);
        out.writeShort(-1);
      });
    });
    atom("stts", () -> integer(0, 1, count, 1));
    atom("stsc", () -> integer(0, 1, 1, 1, 1));
    atom("stsz", () -> { integer(0, 0, count); integer(sizes); });
    atom("co64", () -> {
      integer(0, count);
      for (long offset : offsets) out.writeLong(offset);
    });
  }

  private interface Body { void write() throws IOException; }

  private void atom(String name, Body body) throws IOException {
    long start = out.getFilePointer();
    integer(0);
    tag(name);
    body.write();
    long end = out.getFilePointer();
    out.seek(start);
    integer(Math.toIntExact(end - start));
    out.seek(end);
  }

  private void matrix() throws IOException {
    integer(65536, 0, 0, 0, 65536, 0, 0, 0, 1 << 30);
  }

  private void integer(int... values) throws IOException {
    for (int value : values) out.writeInt(value);
  }

  private void tag(String name) throws IOException { out.writeBytes(name); }
  private void zeros(int bytes) throws IOException { out.write(new byte[bytes]); }

  public void close() throws IOException {
    writer.dispose();
    out.close();
  }
}
