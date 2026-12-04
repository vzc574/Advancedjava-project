package et.epl.controller;

import et.epl.service.Msg;

import et.epl.dto.NewsForm;
import et.epl.entity.News;
import et.epl.repository.ClubRepository;
import et.epl.security.CurrentUser;
import et.epl.service.BusinessRuleException;
import et.epl.service.NewsService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** /admin/news: create, edit, publish, unpublish, delete news (ADMIN only, see SecurityConfig). */
@Controller
@RequestMapping("/admin/news")
public class AdminNewsController {

    private final NewsService newsService;
    private final ClubRepository clubRepository;
    private final CurrentUser currentUser;

    public AdminNewsController(NewsService newsService, ClubRepository clubRepository, CurrentUser currentUser) {
        this.newsService = newsService;
        this.clubRepository = clubRepository;
        this.currentUser = currentUser;
    }

    @GetMapping
    public String list(Model model) {
        model.addAttribute("news", newsService.adminList());
        return "admin/news";
    }

    @GetMapping("/new")
    public String createForm(Model model) {
        if (!model.containsAttribute("newsForm")) {
            model.addAttribute("newsForm", new NewsForm());
        }
        return form(model, null, null);
    }

    @PostMapping
    public String create(@Valid @ModelAttribute("newsForm") NewsForm form, BindingResult errors,
                         HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            form.setImage(null);
            Flash.formErrors(ra, "newsForm", form, errors);
            return "redirect:/admin/news/new";
        }
        try {
            News n = newsService.create(form, currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.adminNews.newsSavedAsADraft", n.getTitle()));
            return "redirect:/admin/news";
        } catch (BusinessRuleException e) {
            form.setImage(null);
            Flash.formRuleError(ra, "newsForm", form, e.getMessage());
            return "redirect:/admin/news/new";
        }
    }

    @GetMapping("/{id}/edit")
    public String editForm(@PathVariable Integer id, Model model) {
        if (!model.containsAttribute("newsForm")) {
            model.addAttribute("newsForm", newsService.formFor(id));
        }
        return form(model, id, newsService.imageUrl(id));
    }

    @PostMapping("/{id}")
    public String update(@PathVariable Integer id, @Valid @ModelAttribute("newsForm") NewsForm form, BindingResult errors,
                         HttpServletRequest request, RedirectAttributes ra) {
        if (errors.hasErrors()) {
            form.setImage(null);
            Flash.formErrors(ra, "newsForm", form, errors);
            return "redirect:/admin/news/" + id + "/edit";
        }
        try {
            newsService.update(id, form, currentUser.id(), request.getRemoteAddr());
            Flash.success(ra, Msg.t("flash.adminNews.newsSaved", id));
            return "redirect:/admin/news";
        } catch (BusinessRuleException e) {
            form.setImage(null);
            Flash.formRuleError(ra, "newsForm", form, e.getMessage());
            return "redirect:/admin/news/" + id + "/edit";
        }
    }

    @PostMapping("/{id}/publish")
    public String publish(@PathVariable Integer id, HttpServletRequest request, RedirectAttributes ra) {
        newsService.publish(id, currentUser.id(), request.getRemoteAddr());
        Flash.success(ra, Msg.t("flash.adminNews.newsIsNowPublishedOn", id));
        return "redirect:/admin/news";
    }

    @PostMapping("/{id}/unpublish")
    public String unpublish(@PathVariable Integer id, HttpServletRequest request, RedirectAttributes ra) {
        newsService.unpublish(id, currentUser.id(), request.getRemoteAddr());
        Flash.success(ra, Msg.t("flash.adminNews.newsIsBackToDraft", id));
        return "redirect:/admin/news";
    }

    @PostMapping("/{id}/delete")
    public String delete(@PathVariable Integer id, HttpServletRequest request, RedirectAttributes ra) {
        newsService.delete(id, currentUser.id(), request.getRemoteAddr());
        Flash.success(ra, Msg.t("flash.adminNews.newsDeleted", id));
        return "redirect:/admin/news";
    }

    private String form(Model model, Integer id, String imageUrl) {
        model.addAttribute("newsId", id);
        model.addAttribute("imageUrl", imageUrl);
        model.addAttribute("clubs", clubRepository.findAllByOrderByNameAsc());
        return "admin/news-form";
    }
}
