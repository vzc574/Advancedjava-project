package et.epl;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.messaging.converter.JacksonJsonMessageConverter;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import java.lang.reflect.Type;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * The live auction over a real server: STOMP CONNECT on /ws needs a logged-in DIRECTOR or MANAGER (session cookie)
 * AND the CSRF token in the CONNECT headers. A message sent to /topic/auction/{id} reaches the subscriber.
 * Sends nothing to the database.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class WebSocketSecurityTest {

    @LocalServerPort int port;
    @Autowired SimpMessagingTemplate broker;

    private static final Pattern LOGIN_CSRF = Pattern.compile("name=\"_csrf\"\\s+value=\"([^\"]+)\"|value=\"([^\"]+)\"\\s+name=\"_csrf\"");
    private static final Pattern PAGE_CSRF = Pattern.compile("data-csrf-token=\"([^\"]+)\"");

    /** a logged-in browser: its cookies and the CSRF token from the market page */
    private record Browser(String cookie, String csrf) {
    }

    private static String find(Pattern p, String html) {
        Matcher m = p.matcher(html);
        if (!m.find()) {
            throw new AssertionError("pattern not found: " + p);
        }
        return m.group(1) != null ? m.group(1) : m.group(2);
    }

    private Browser login(String user, String page) throws Exception {
        CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        HttpClient http = HttpClient.newBuilder().cookieHandler(cookies).followRedirects(HttpClient.Redirect.NEVER).build();
        String base = "http://localhost:" + port;
        String loginPage = http.send(HttpRequest.newBuilder(URI.create(base + "/login")).build(),
                HttpResponse.BodyHandlers.ofString()).body();
        String form = "username=" + user + "&password=1234&_csrf="
                + URLEncoder.encode(find(LOGIN_CSRF, loginPage), StandardCharsets.UTF_8);
        HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(base + "/login"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form)).build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(302, r.statusCode());
        HttpResponse<String> market = http.send(HttpRequest.newBuilder(URI.create(base + page)).build(),
                HttpResponse.BodyHandlers.ofString());
        String csrf = market.statusCode() == 200 && market.body().contains("data-csrf-token")
                ? find(PAGE_CSRF, market.body()) : null;
        StringBuilder cookie = new StringBuilder();
        cookies.getCookieStore().getCookies().forEach(c -> cookie.append(cookie.isEmpty() ? "" : "; ").append(c.toString()));
        return new Browser(cookie.toString(), csrf);
    }

    private StompSession connect(Browser b, String csrfToken) throws Exception {
        WebSocketStompClient client = new WebSocketStompClient(new StandardWebSocketClient());
        client.setMessageConverter(new JacksonJsonMessageConverter());
        WebSocketHttpHeaders handshake = new WebSocketHttpHeaders();
        handshake.add("Cookie", b.cookie());
        StompHeaders connect = new StompHeaders();
        if (csrfToken != null) {
            connect.add("X-CSRF-TOKEN", csrfToken);
        }
        return client.connectAsync(URI.create("ws://localhost:" + port + "/ws"), handshake, connect,
                new StompSessionHandlerAdapter() { }).get(10, TimeUnit.SECONDS);
    }

    @Test
    void directorWithCsrfReceivesAuctionUpdates() throws Exception {
        Browser director = login("director1", "/market/transfer-market");
        assertNotNull(director.csrf());
        StompSession session = connect(director, director.csrf());
        BlockingQueue<Map<?, ?>> received = new ArrayBlockingQueue<>(5);
        session.subscribe("/topic/auction/1", new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return Map.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                received.add((Map<?, ?>) payload);
            }
        });
        Map<?, ?> msg = null;
        for (int i = 0; i < 20 && msg == null; i++) {        // the SUBSCRIBE may arrive a moment after the send
            broker.convertAndSend("/topic/auction/1", (Object) Map.of("type", "BID", "listingId", 1, "amount", 900000));
            msg = received.poll(250, TimeUnit.MILLISECONDS);
        }
        assertNotNull(msg, "no message on /topic/auction/1");
        assertEquals("BID", msg.get("type"));
        session.disconnect();
    }

    @Test
    void managerMayWatch() throws Exception {
        Browser manager = login("manager1", "/market/transfer-market");
        connect(manager, manager.csrf()).disconnect();
    }

    @Test
    void connectWithoutCsrfTokenIsRefused() throws Exception {
        Browser director = login("director1", "/market/transfer-market");
        assertThrows(ExecutionException.class, () -> connect(director, null));
        assertThrows(ExecutionException.class, () -> connect(director, "not-the-token"));
    }

    @Test
    void playerCannotOpenTheSocket() throws Exception {
        Browser player = login("player5", "/player/transfer-offers");
        assertThrows(ExecutionException.class, () -> connect(player, "anything"));
    }
}
