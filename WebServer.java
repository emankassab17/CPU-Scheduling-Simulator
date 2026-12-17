import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.awt.Desktop;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.BindException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Lightweight local web bridge built on the JDK's com.sun.net.httpserver.HttpServer.
 * Serves web/index.html, web/styles.css, web/app.js and exposes JSON endpoints
 * that call SimulationController, which drives the original Scheduler classes.
 */
public class WebServer {

    public static final int DEFAULT_PORT = 8080;
    private static final int PORT_ATTEMPTS = 10;

    private static final Map<String, String> CONTENT_TYPES = new HashMap<String, String>();

    static {
        CONTENT_TYPES.put("html", "text/html; charset=utf-8");
        CONTENT_TYPES.put("css", "text/css; charset=utf-8");
        CONTENT_TYPES.put("js", "application/javascript; charset=utf-8");
        CONTENT_TYPES.put("json", "application/json; charset=utf-8");
        CONTENT_TYPES.put("svg", "image/svg+xml");
        CONTENT_TYPES.put("png", "image/png");
        CONTENT_TYPES.put("jpg", "image/jpeg");
        CONTENT_TYPES.put("ico", "image/x-icon");
        CONTENT_TYPES.put("woff2", "font/woff2");
    }

    private final SimulationController controller = new SimulationController();
    private final Path webRoot;

    private HttpServer server;
    private ExecutorService executor;

    public WebServer(Path webRoot) {
        this.webRoot = webRoot;
    }

    // ------------------------------------------------------------------
    // Launch
    // ------------------------------------------------------------------

    public static void launch(String[] args) {

        int port = DEFAULT_PORT;
        boolean openBrowser = true;

        for (String arg : args) {
            if (arg.startsWith("--port=")) {
                try {
                    port = Integer.parseInt(arg.substring("--port=".length()).trim());
                } catch (NumberFormatException e) {
                    System.out.println("Ignoring invalid port: " + arg);
                }
            } else if (arg.equals("--no-browser")) {
                openBrowser = false;
            }
        }

        Path root = locateWebRoot();
        WebServer webServer = new WebServer(root);

        int actualPort;
        try {
            actualPort = webServer.start(port);
        } catch (IOException e) {
            System.err.println("Could not start the web server: " + e.getMessage());
            return;
        }

        String url = "http://localhost:" + actualPort + "/";

        System.out.println();
        System.out.println("==================================================");
        System.out.println("  Nucleus Scheduler - Advanced Command Center");
        System.out.println("  Java engine running at " + url);
        System.out.println("  Web files: " + (root == null ? "classpath:/web" : root.toString()));
        System.out.println("  Close this window (or press Ctrl+C) to stop.");
        System.out.println("==================================================");
        System.out.println();

        if (root == null && WebServer.class.getResource("/web/index.html") == null) {
            System.err.println("WARNING: web/index.html was not found. Run the program from the project folder "
                    + "or pass -Dnucleus.web=/full/path/to/web");
        }

        if (openBrowser) {
            openBrowser(url);
        }
    }

    public int start(int preferredPort) throws IOException {

        IOException lastError = null;

        for (int attempt = 0; attempt < PORT_ATTEMPTS; attempt++) {

            int port = preferredPort + attempt;

            try {
                server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
            } catch (BindException e) {
                System.out.println("Port " + port + " is busy, trying " + (port + 1) + "...");
                lastError = e;
                continue;
            }

            server.createContext("/api/", this::handleApi);
            server.createContext("/", this::handleStatic);

            executor = Executors.newFixedThreadPool(4);
            server.setExecutor(executor);
            server.start();

            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                server.stop(0);
                executor.shutdownNow();
            }));

            return port;
        }

        throw lastError == null ? new IOException("No free port found.") : lastError;
    }

    // ------------------------------------------------------------------
    // REST API
    // ------------------------------------------------------------------

    private void handleApi(HttpExchange exchange) throws IOException {

        try {
            String method = exchange.getRequestMethod().toUpperCase();
            String path = exchange.getRequestURI().getPath();

            if (path.endsWith("/") && path.length() > 1) {
                path = path.substring(0, path.length() - 1);
            }

            if (method.equals("OPTIONS")) {
                sendBytes(exchange, 204, "text/plain", new byte[0]);
                return;
            }

            if (path.equals("/api/ping")) {
                Map<String, Object> pong = new LinkedHashMap<String, Object>();
                pong.put("ok", true);
                pong.put("engine", "Java " + System.getProperty("java.version"));
                sendJson(exchange, 200, pong);
                return;
            }

            boolean isRead = path.equals("/api/state");

            if (!isRead && !method.equals("POST")) {
                sendError(exchange, 405, "Use POST for " + path);
                return;
            }

            byte[] rawBody = method.equals("POST") ? readAll(exchange.getRequestBody()) : new byte[0];

            Map<String, Object> response = new LinkedHashMap<String, Object>();
            int status = 200;

            synchronized (controller) {

                try {
                    Map<String, Object> body = rawBody.length == 0
                            ? Collections.<String, Object>emptyMap()
                            : parseBody(rawBody);

                    switch (path) {
                        case "/api/state":
                            break;

                        case "/api/process/add":
                            controller.addProcess(requireInt(body, "arrival"), requireInt(body, "burst"));
                            break;

                        case "/api/process/remove":
                            controller.removeProcess(requireInt(body, "id"));
                            break;

                        case "/api/process/clear":
                            controller.clearAll();
                            break;

                        case "/api/simulate/start":
                            controller.startSimulation(optionalInt(body, "quantum"));
                            break;

                        case "/api/simulate/step":
                            controller.nextStep();
                            break;

                        case "/api/simulate/run":
                            controller.runToEnd();
                            break;

                        case "/api/simulate/reset":
                            controller.resetSimulation();
                            break;

                        case "/api/simulate/seek":
                            controller.seek(requireInt(body, "step"));
                            break;

                        case "/api/history/undo":
                            controller.undo();
                            break;

                        case "/api/history/redo":
                            controller.redo();
                            break;

                        case "/api/settings":
                            if (body.containsKey("algorithm")) {
                                controller.setAlgorithm(String.valueOf(body.get("algorithm")));
                            }
                            if (body.containsKey("quantum")) {
                                controller.setQuantum(requireInt(body, "quantum"));
                            }
                            break;

                        case "/api/compare":
                            response.put("compare", controller.compareQuanta());
                            break;

                        default:
                            sendError(exchange, 404, "Unknown endpoint: " + path);
                            return;
                    }

                    response.put("ok", true);

                } catch (SimulationController.ApiException e) {
                    status = 400;
                    response.put("ok", false);
                    response.put("error", e.getMessage());
                }

                response.put("state", controller.getState());
            }

            sendJson(exchange, status, response);

        } catch (Exception e) {
            e.printStackTrace();
            sendError(exchange, 500, "Internal error: " + e);
        } finally {
            exchange.close();
        }
    }

    private static Map<String, Object> parseBody(byte[] bytes) {

        String text = new String(bytes, StandardCharsets.UTF_8);

        Object parsed;
        try {
            parsed = Json.parse(text);
        } catch (IllegalArgumentException e) {
            throw new SimulationController.ApiException("Invalid request body: " + e.getMessage());
        }

        if (!(parsed instanceof Map)) {
            return new LinkedHashMap<String, Object>();
        }

        @SuppressWarnings("unchecked")
        Map<String, Object> map = (Map<String, Object>) parsed;
        return map;
    }

    private static int requireInt(Map<String, Object> body, String key) {

        Integer value = optionalInt(body, key);

        if (value == null) {
            throw new SimulationController.ApiException("Please enter valid numbers!");
        }

        return value.intValue();
    }

    private static Integer optionalInt(Map<String, Object> body, String key) {

        Object value = body.get(key);

        if (value == null) {
            return null;
        }

        if (value instanceof Number) {
            double d = ((Number) value).doubleValue();
            if (d != Math.rint(d) || d > Integer.MAX_VALUE || d < Integer.MIN_VALUE) {
                throw new SimulationController.ApiException("Please enter valid numbers!");
            }
            return Integer.valueOf((int) d);
        }

        String text = String.valueOf(value).trim();

        if (text.isEmpty()) {
            return null;
        }

        try {
            return Integer.valueOf(Integer.parseInt(text));
        } catch (NumberFormatException e) {
            throw new SimulationController.ApiException("Please enter valid numbers!");
        }
    }

    // ------------------------------------------------------------------
    // Static files
    // ------------------------------------------------------------------

    private void handleStatic(HttpExchange exchange) throws IOException {

        try {
            String method = exchange.getRequestMethod().toUpperCase();

            if (!method.equals("GET") && !method.equals("HEAD")) {
                sendBytes(exchange, 405, "text/plain; charset=utf-8",
                        "Method not allowed".getBytes(StandardCharsets.UTF_8));
                return;
            }

            String path = URLDecoder.decode(exchange.getRequestURI().getRawPath(), "UTF-8");

            if (path.equals("/") || path.isEmpty()) {
                path = "/index.html";
            }

            if (path.contains("..") || path.contains("\\") || path.contains("\0")) {
                sendBytes(exchange, 403, "text/plain; charset=utf-8",
                        "Forbidden".getBytes(StandardCharsets.UTF_8));
                return;
            }

            byte[] content = loadWebFile(path.substring(1));

            if (content == null) {
                sendBytes(exchange, 404, "text/plain; charset=utf-8",
                        ("Not found: " + path).getBytes(StandardCharsets.UTF_8));
                return;
            }

            String extension = path.contains(".") ? path.substring(path.lastIndexOf('.') + 1).toLowerCase() : "";
            String type = CONTENT_TYPES.containsKey(extension)
                    ? CONTENT_TYPES.get(extension)
                    : "application/octet-stream";

            if (method.equals("HEAD")) {
                exchange.getResponseHeaders().set("Content-Type", type);
                exchange.sendResponseHeaders(200, -1);
                return;
            }

            sendBytes(exchange, 200, type, content);

        } finally {
            exchange.close();
        }
    }

    private byte[] loadWebFile(String relativePath) throws IOException {

        if (webRoot != null) {
            Path file = webRoot.resolve(relativePath).normalize();
            if (file.startsWith(webRoot) && Files.isRegularFile(file)) {
                return Files.readAllBytes(file);
            }
        }

        InputStream in = WebServer.class.getResourceAsStream("/web/" + relativePath);

        if (in == null) {
            return null;
        }

        try {
            return readAll(in);
        } finally {
            in.close();
        }
    }

    /**
     * Finds the "web" folder. Checks, in order: -Dnucleus.web, the working
     * directory, and the folders around the compiled classes (works for
     * terminal builds, IntelliJ, Eclipse and NetBeans output folders).
     */
    static Path locateWebRoot() {

        List<Path> candidates = new ArrayList<Path>();

        String override = System.getProperty("nucleus.web");
        if (override != null && !override.trim().isEmpty()) {
            candidates.add(Paths.get(override.trim()));
        }

        Path workingDir = Paths.get(System.getProperty("user.dir"));
        candidates.add(workingDir.resolve("web"));
        candidates.add(workingDir.resolve("src").resolve("web"));
        candidates.add(workingDir.resolve("CPU Scheduling Simulator").resolve("web"));

        try {
            Path classesDir = Paths.get(WebServer.class.getProtectionDomain()
                    .getCodeSource().getLocation().toURI());
            if (Files.isRegularFile(classesDir)) {
                classesDir = classesDir.getParent();
            }
            Path current = classesDir;
            for (int level = 0; level < 5 && current != null; level++) {
                candidates.add(current.resolve("web"));
                candidates.add(current.resolve("src").resolve("web"));
                current = current.getParent();
            }
        } catch (Exception e) {
            System.out.println("Could not inspect the class location: " + e.getMessage());
        }

        for (Path candidate : candidates) {
            Path normalized = candidate.toAbsolutePath().normalize();
            if (Files.isRegularFile(normalized.resolve("index.html"))) {
                return normalized;
            }
        }

        return null;
    }

    // ------------------------------------------------------------------
    // Response helpers
    // ------------------------------------------------------------------

    private static void sendJson(HttpExchange exchange, int status, Object payload) throws IOException {
        byte[] bytes = Json.stringify(payload).getBytes(StandardCharsets.UTF_8);
        sendBytes(exchange, status, "application/json; charset=utf-8", bytes);
    }

    private static void sendError(HttpExchange exchange, int status, String message) throws IOException {
        Map<String, Object> error = new LinkedHashMap<String, Object>();
        error.put("ok", false);
        error.put("error", message);
        sendJson(exchange, status, error);
    }

    private static void sendBytes(HttpExchange exchange, int status, String contentType, byte[] bytes)
            throws IOException {

        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");

        if (status == 204 || bytes.length == 0) {
            exchange.sendResponseHeaders(status, -1);
            return;
        }

        exchange.sendResponseHeaders(status, bytes.length);

        OutputStream out = exchange.getResponseBody();
        try {
            out.write(bytes);
        } finally {
            out.close();
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {

        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int read;

        while ((read = in.read(chunk)) != -1) {
            buffer.write(chunk, 0, read);
        }

        return buffer.toByteArray();
    }

    // ------------------------------------------------------------------
    // Browser
    // ------------------------------------------------------------------

    static void openBrowser(String url) {

        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(new URI(url));
                return;
            }
        } catch (Exception e) {
            System.out.println("Desktop browse failed (" + e.getMessage() + "), trying the system command.");
        }

        String os = System.getProperty("os.name", "").toLowerCase();

        try {
            if (os.contains("win")) {
                new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", url).start();
            } else if (os.contains("mac")) {
                new ProcessBuilder("open", url).start();
            } else {
                new ProcessBuilder("xdg-open", url).start();
            }
        } catch (IOException e) {
            System.out.println("Open " + url + " in your browser.");
        }
    }
}
