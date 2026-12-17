import javax.swing.SwingUtilities;

public class Main {

    public static void main(String[] args) {

        // Optional: "java Main --swing" still opens the old Swing window.
        for (String arg : args) {
            if (arg.equalsIgnoreCase("--swing")) {
                SwingUtilities.invokeLater(() -> {
                    new MainFrame();
                });
                return;
            }
        }

        // Default: start the web GUI (http://localhost:8080) and open the browser.
        WebServer.launch(args);
    }
}
