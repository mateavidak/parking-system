package rs.ac.uns.ftn.sep.psp.callback;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import rs.ac.uns.ftn.sep.psp.api.ApiException;

/**
 * Provider callbacks: POST /api/v1/plugin-callbacks/{code} (e.g. CARD from the bank, Z5). The body is
 * read as the raw string that was signed; the handler is chosen only by code.
 */
@RestController
@RequestMapping("/api/v1/plugin-callbacks")
public class PluginCallbackController {

    private final Map<String, PluginCallbackHandler> handlers;

    public PluginCallbackController(List<PluginCallbackHandler> handlers) {
        Map<String, PluginCallbackHandler> map = new HashMap<>();
        handlers.forEach(handler -> map.put(handler.code(), handler));
        this.handlers = Map.copyOf(map);
    }

    @PostMapping("/{code}")
    Map<String, String> callback(@PathVariable String code, @RequestHeader HttpHeaders headers,
            @RequestBody(required = false) String rawBody) {
        PluginCallbackHandler handler = handlers.get(code);
        if (handler == null) {
            throw ApiException.notFound("Nepoznat način plaćanja");
        }
        handler.handle(headers, rawBody == null ? "" : rawBody);
        return Map.of("status", "OK");
    }
}
