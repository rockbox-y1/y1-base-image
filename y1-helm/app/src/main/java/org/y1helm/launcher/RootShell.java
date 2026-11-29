package org.y1helm.launcher;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

public class RootShell {

    public static boolean run(String command) {
        Process process = null;
        try {
            process = Runtime.getRuntime().exec(new String[]{"su", "-c", command});
            int exitCode = process.waitFor();
            return exitCode == 0;
        } catch (Exception e) {
            return false;
        } finally {
            if (process != null) {
                process.destroy();
            }
        }
    }

    public static String exec(String command) {
        Process process = null;
        try {
            process = Runtime.getRuntime().exec(new String[]{"su", "-c", command});
            String output = read(process.getInputStream());
            int exitCode = process.waitFor();
            if (exitCode != 0) {
                return null;
            }
            return output;
        } catch (Exception e) {
            return null;
        } finally {
            if (process != null) {
                process.destroy();
            }
        }
    }

    /** Runs one command through su and returns its standard output even when the command reports a failure through its exit code. `pm`
     * answers a rejected install with a message and still exits with 0, so a caller that names the reason needs the output of both cases */
    public static String execOutput(String command) {
        Process process = null;
        try {
            process = Runtime.getRuntime().exec(new String[]{"su", "-c", command});
            String output = read(process.getInputStream());
            process.waitFor();
            return output;
        } catch (Exception e) {
            return null;
        } finally {
            if (process != null) {
                process.destroy();
            }
        }
    }

    public static byte[] execBytes(String command) {
        Process process = null;
        try {
            process = Runtime.getRuntime().exec(new String[]{"su", "-c", command});
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            InputStream in = process.getInputStream();
            byte[] buffer = new byte[8192];
            int read = in.read(buffer);
            while (read > 0) {
                out.write(buffer, 0, read);
                read = in.read(buffer);
            }
            int exitCode = process.waitFor();
            if (exitCode != 0) {
                return null;
            }
            return out.toByteArray();
        } catch (Exception e) {
            return null;
        } finally {
            if (process != null) {
                process.destroy();
            }
        }
    }

    public static boolean runWithInput(String command, String input) {
        Process process = null;
        try {
            process = Runtime.getRuntime().exec(new String[]{"su", "-c", command});
            OutputStream out = process.getOutputStream();
            out.write(input.getBytes("UTF-8"));
            out.flush();
            out.close();
            return process.waitFor() == 0;
        } catch (Exception e) {
            return false;
        } finally {
            if (process != null) {
                process.destroy();
            }
        }
    }

    /** Start one command through su and give up the wait after a short while */
    public static boolean runBackground(String command) {
        Process process;
        try {
            process = Runtime.getRuntime().exec(new String[]{"su", "-c", command});
        } catch (Exception e) {
            return false;
        }
        try {
            long deadline = System.currentTimeMillis() + 2000;
            while (System.currentTimeMillis() < deadline) {
                try {
                    return process.exitValue() == 0;
                } catch (IllegalThreadStateException stillRunning) {
                    // Command runs, ask again shortly
                }
                try {
                    Thread.sleep(50);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return true;
                }
            }
            return true;
        } finally {
            process.destroy();
        }
    }

    private static String read(InputStream in) throws Exception {
        StringBuilder text = new StringBuilder();
        byte[] buffer = new byte[1024];
        int read = in.read(buffer);
        while (read > 0) {
            text.append(new String(buffer, 0, read));
            read = in.read(buffer);
        }
        return text.toString();
    }
}
