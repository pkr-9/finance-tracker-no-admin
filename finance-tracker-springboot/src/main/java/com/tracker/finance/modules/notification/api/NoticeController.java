package com.tracker.finance.modules.notification.api;

import com.tracker.finance.modules.notification.application.NoticeService;
import com.tracker.finance.shared.errors.TargetApi;
import com.tracker.finance.shared.identifiers.RequestCommand;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

@RestController @TargetApi @RequestMapping("/api/v1/notifications")
public final class NoticeController {
    private final NoticeService notices;
    public NoticeController(NoticeService notices){this.notices=notices;}
    @GetMapping @Operation(operationId="NOTICE-LIST")
    public NoticeService.NoticePage list(@RequestParam(defaultValue="false") boolean unreadOnly,@RequestParam(required=false) String cursor,@RequestParam(required=false) Integer limit) {
        return notices.list(unreadOnly,cursor,limit);
    }
    @PostMapping("/{id}/read") @Operation(operationId="NOTICE-READ")
    public NoticeService.NoticeView read(@PathVariable UUID id,HttpServletRequest request){return notices.read(id,RequestCommand.from(request));}
}
