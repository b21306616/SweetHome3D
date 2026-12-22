package com.eteks.sweethome3d.j3d;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.nio.file.Path;
import static java.lang.foreign.ValueLayout.*;

/** Scoped to the private Blender child. Only suspend inside a kill-on-close job,
 * so a crashed editor can never leave a suspended Blender behind. */
final class WorkerPause implements AutoCloseable {
  private final MemorySegment job, child;

  static WorkerPause attach(Process process) {
    if (!WorkerMetrics.windows()) return null;
    try { return new WorkerPause(process); }
    catch (RuntimeException | LinkageError unavailable) { return null; }
  }

  private static class Windows {
    private static SymbolLookup library(String name) {
      return SymbolLookup.libraryLookup(Path.of(System.getenv("SystemRoot"), "System32", name), Arena.global());
    }
    private static MethodHandle function(SymbolLookup lib, String name, MemoryLayout result, MemoryLayout... args) {
      return Linker.nativeLinker().downcallHandle(lib.find(name).orElseThrow(), FunctionDescriptor.of(result, args));
    }
    static final SymbolLookup KERNEL = library("kernel32.dll"), NT = library("ntdll.dll");
    static final MethodHandle CREATE = function(KERNEL, "CreateJobObjectW", ADDRESS, ADDRESS, ADDRESS);
    static final MethodHandle OPEN = function(KERNEL, "OpenProcess", ADDRESS, JAVA_INT, JAVA_INT, JAVA_INT);
    static final MethodHandle SET = function(KERNEL, "SetInformationJobObject", JAVA_INT, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT);
    static final MethodHandle ASSIGN = function(KERNEL, "AssignProcessToJobObject", JAVA_INT, ADDRESS, ADDRESS);
    static final MethodHandle CLOSE = function(KERNEL, "CloseHandle", JAVA_INT, ADDRESS);
    static final MethodHandle PAUSE = function(NT, "NtSuspendProcess", JAVA_INT, ADDRESS);
    static final MethodHandle RESUME = function(NT, "NtResumeProcess", JAVA_INT, ADDRESS);
  }

  private static Object call(MethodHandle handle, Object... args) {
    try { return handle.invokeWithArguments(args); }
    catch (Throwable ex) { throw new IllegalStateException(ex); }
  }

  private WorkerPause(Process process) {
    job = (MemorySegment)call(Windows.CREATE, MemorySegment.NULL, MemorySegment.NULL);
    if (job.address() == 0) throw new IllegalStateException();
    MemorySegment handle = MemorySegment.NULL;
    try (Arena arena = Arena.ofConfined()) {
      // JOBOBJECT_EXTENDED_LIMIT_INFORMATION, JobObjectExtendedLimitInformation.
      var limits = arena.allocate(144, 8);
      limits.set(JAVA_INT, 16, 0x2000);
      if ((int)call(Windows.SET, job, 9, limits, 144) == 0) throw new IllegalStateException();
      // SUSPEND_RESUME, SET_QUOTA, TERMINATE. Verify the original Process is still alive
      // after opening by PID and use this fixed handle for every subsequent operation.
      handle = (MemorySegment)call(Windows.OPEN, 0x901, 0, (int)process.pid());
      if (handle.address() == 0 || !process.isAlive() || (int)call(Windows.ASSIGN, job, handle) == 0)
        throw new IllegalStateException();
      child = handle;
    } catch (RuntimeException ex) {
      if (handle.address() != 0) call(Windows.CLOSE, handle);
      call(Windows.CLOSE, job);
      throw ex;
    }
  }

  boolean suspend() { return (int)call(Windows.PAUSE, child) == 0; }
  boolean resume() { return (int)call(Windows.RESUME, child) == 0; }

  public void close() {
    call(Windows.CLOSE, child);
    call(Windows.CLOSE, job);
  }
}
