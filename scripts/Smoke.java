import java.io.*; import java.net.URI; import java.net.http.*; import java.util.concurrent.*;

/** Runs inside the finished Windows folder, with its own small Java: does everything load that is only used later? See smoke.sh. */
class Smoke {
    static Object keep;
    public static void main(String[] a) throws Exception {
        var home = new File(a[0]); System.setProperty("javafx.cachedir", new File(home, "fx").getPath()); System.setProperty("jna.tmpdir", a[0]); System.setProperty("java.io.tmpdir", a[0]);
        var sealed = com.sun.jna.platform.win32.Crypt32Util.cryptProtectData("test".getBytes()); System.out.println("DPAPI: " + new String(com.sun.jna.platform.win32.Crypt32Util.cryptUnprotectData(sealed)));
        var c = com.microsoft.aad.msal4j.PublicClientApplication.builder("11111111-2222-3333-4444-555555555555").authority("https://login.microsoftonline.com/consumers/").build(); System.out.println("MSAL: accounts " + c.getAccounts().get().size());
        System.out.println("Tink: " + new com.google.crypto.tink.subtle.AesGcmJce(new byte[32]).encrypt(new byte[10], new byte[0]).length + " bytes"); java.security.KeyFactory.getInstance("EC"); java.security.Signature.getInstance("SHA256withECDSA");
        var http = HttpClient.newHttpClient(); for (var u : new String[]{"https://graph.microsoft.com/v1.0/me", "https://github.com"}) System.out.println(u + ": " + http.send(HttpRequest.newBuilder(URI.create(u)).build(), HttpResponse.BodyHandlers.discarding()).statusCode());
        System.out.println("PDF: " + org.apache.pdfbox.Loader.loadPDF(new File(a[1])).getNumberOfPages() + " pages"); Class.forName("com.google.zxing.qrcode.QRCodeWriter"); Class.forName("org.sqlite.JDBC");
        var waves = new app.notetaking.data.recording.SoundReader(() -> kotlin.Unit.INSTANCE).withWindows(new File(a[2]), w -> kotlin.Unit.INSTANCE); System.out.println("Sound waves: " + (waves == null ? "FAILED" : waves.getLoudness().length + " values"));
        System.out.println("WAV: " + (javax.sound.sampled.AudioSystem.getAudioFileTypes().length > 0));
        var done = new CompletableFuture<String>(); javafx.application.Platform.startup(() -> { try { var m = new javafx.scene.media.MediaPlayer(new javafx.scene.media.Media(new File(a[2]).toURI().toString())); keep = m; m.setMute(true); m.setOnReady(() -> done.complete("" + m.getTotalDuration())); m.setOnError(() -> done.complete("error " + m.getError())); } catch (Throwable e) { done.complete("error " + e); } });
        System.out.println("Sound: " + done.get(20, TimeUnit.SECONDS)); System.exit(0);
    }
}
