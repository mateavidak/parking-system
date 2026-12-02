package rs.ac.uns.ftn.sep.bank.web;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.view.RedirectView;

/** Browsers ask for {@code /favicon.ico} on their own; the bank only has an SVG icon. */
@Controller
public class FaviconController {

    @GetMapping("/favicon.ico")
    public ModelAndView faviconIco() {
        RedirectView redirect = new RedirectView("/favicon.svg", true);
        redirect.setStatusCode(HttpStatus.MOVED_PERMANENTLY);
        redirect.setExposeModelAttributes(false);
        return new ModelAndView(redirect);
    }
}
