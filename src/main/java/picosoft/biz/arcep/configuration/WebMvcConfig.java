package picosoft.biz.arcep.configuration;

import org.springframework.context.annotation.Configuration;
import org.springframework.format.FormatterRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final AccesDemandeurInterceptor accesDemandeurInterceptor;

    public WebMvcConfig(AccesDemandeurInterceptor accesDemandeurInterceptor) {
        this.accesDemandeurInterceptor = accesDemandeurInterceptor;
    }

    /** Le demandeur en ligne n'atteint pas les points d'entree internes (09/11/2026). */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(accesDemandeurInterceptor).addPathPatterns("/api/**");
    }
    @Override
    public void addFormatters(FormatterRegistry registry) {
        registry.addConverter(new StringToZonedDateTimeConverter());
    }
}
