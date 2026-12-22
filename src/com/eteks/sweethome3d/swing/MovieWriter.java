package com.eteks.sweethome3d.swing;

import java.awt.image.BufferedImage;
import java.io.*;
import java.util.zip.CRC32;
import javax.imageio.*;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/** Streams one independently decodable JPEG per QuickTime chunk, with 64-bit offsets. */
final class MovieWriter implements Closeable {
  private final RandomAccessFile out;
  private final int width, height, fps;
  private final long[] offsets;
  private final int[] sizes;
  private final ImageWriter writer;
  private RandomAccessFile journal;
  private int count;
  private long media;

  MovieWriter(File file, int width, int height, int fps, int frames) throws IOException {
    this(file, width, height, fps, frames, null);
  }

  MovieWriter(File file, int width, int height, int fps, int frames, File index) throws IOException {
    this(file, width, height, fps, frames, index, () -> false);
  }

  MovieWriter(File file, int width, int height, int fps, int frames, File index,
              java.util.function.BooleanSupplier cancelled) throws IOException {
    this.width = width;
    this.height = height;
    this.fps = fps;
    this.offsets = new long[frames];
    this.sizes = new int[frames];
    this.writer = ImageIO.getImageWritersByFormatName("JPEG").next();
    this.out = new RandomAccessFile(file, "rw");
    try {
      if (index != null) journal = new RandomAccessFile(index, "rw");
      // Rebuild the fixed header even after interruption while patching the mdat size.
      out.seek(0);
      atom("ftyp", () -> { tag("qt  "); integer(0); tag("qt  "); });
      media = out.getFilePointer();
      integer(1);
      tag("mdat");
      out.writeLong(0);
      if (journal != null) recover(cancelled);
      out.setLength(out.getFilePointer());
    } catch (IOException ex) {
      close();
      throw ex;
    }
  }

  int completed() { return count; }

  // Only an intact prefix of durable, checksummed chunks is reusable. Never trust a
  // partial last record or a moov atom left by a previous attempt.
  private void recover(java.util.function.BooleanSupplier cancelled) throws IOException {
    byte[] buffer = new byte[65536];
    long length = out.length();
    long start = out.getFilePointer();
    while (count < sizes.length && journal.getFilePointer() + 8 <= journal.length()) {
      int size = journal.readInt(), expected = journal.readInt();
      if (size < 4 || size > length - start) break;
      CRC32 crc = new CRC32();
      for (int left = size; left > 0;) {
        if (cancelled.getAsBoolean()) throw new InterruptedIOException("Recovery stopped");
        int n = Math.min(left, buffer.length);
        out.readFully(buffer, 0, n);
        crc.update(buffer, 0, n);
        left -= n;
      }
      if ((int)crc.getValue() != expected) break;
      offsets[count] = start;
      sizes[count++] = size;
      start += size;
    }
    out.seek(start);
    journal.setLength(8L * count);
    journal.seek(8L * count);
  }

  void append(BufferedImage frame) throws IOException {
    if (count >= sizes.length || frame.getWidth() != width || frame.getHeight() != height)
      throw new IOException("Unexpected movie frame");
    long start = out.getFilePointer();
    CRC32 crc = new CRC32();
    try (var stream = new MemoryCacheImageOutputStream(new java.util.zip.CheckedOutputStream(new OutputStream() {
      public void write(int b) throws IOException { out.write(b); }
      public void write(byte[] b, int off, int len) throws IOException { out.write(b, off, len); }
    }, crc))) {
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
    if (journal != null) {
      out.getFD().sync();
      journal.writeInt(sizes[count]);
      journal.writeInt((int)crc.getValue());
      journal.getFD().sync();
    }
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
    try { out.close(); }
    finally { if (journal != null) journal.close(); }
  }
}
