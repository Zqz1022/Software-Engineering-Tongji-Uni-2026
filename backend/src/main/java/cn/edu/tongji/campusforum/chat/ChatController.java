package cn.edu.tongji.campusforum.chat;

import cn.edu.tongji.campusforum.chat.ChatModels.*;
import jakarta.servlet.http.HttpServletRequest;
import java.security.Principal;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/chat")
public class ChatController {
    private final ChatService chat;
    private final ChatTickets tickets;
    public ChatController(ChatService chat, ChatTickets tickets) { this.chat = chat; this.tickets = tickets; }
    private long actor(Principal principal) { return Long.parseLong(principal.getName()); }

    @PostMapping("/conversations")
    public Conversation open(Principal principal, @RequestBody ConversationStart input) {
        if (input.targetUserId() == null) throw ChatService.invalid();
        return chat.open(actor(principal), input.targetUserId());
    }
    @GetMapping("/conversations")
    public Page<Conversation> list(Principal principal, @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") int size) { return chat.list(actor(principal), page, size); }
    @GetMapping("/conversations/{id}")
    public Conversation get(Principal principal, @PathVariable long id) { return chat.get(actor(principal), id); }
    @GetMapping("/conversations/{id}/messages")
    public Window history(Principal principal, @PathVariable long id,
            @RequestParam(required = false) Long beforeSequence, @RequestParam(required = false) Long afterSequence,
            @RequestParam(required = false) Long throughSequence, @RequestParam(defaultValue = "50") int limit) {
        return chat.history(actor(principal), id, beforeSequence, afterSequence, throughSequence, limit);
    }
    @PostMapping("/conversations/{id}/messages")
    public Message send(Principal principal, @PathVariable long id, @RequestBody MessageInput input) {
        return chat.send(actor(principal), id, input.clientRequestId(), input.body());
    }
    @PutMapping("/conversations/{id}/read")
    public Conversation read(Principal principal, @PathVariable long id, @RequestBody ReadPosition input) {
        return chat.read(actor(principal), id, input.readUpToSequence());
    }
    @GetMapping("/blocks")
    public Page<Block> blocks(Principal principal, @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") int size) { return chat.blocks(actor(principal), page, size); }
    @PutMapping("/blocks/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void block(Principal principal, @PathVariable long id) { chat.block(actor(principal), id, true); }
    @DeleteMapping("/blocks/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unblock(Principal principal, @PathVariable long id) { chat.block(actor(principal), id, false); }
    @PostMapping("/socket-tickets")
    @ResponseStatus(HttpStatus.CREATED)
    public SocketTicket ticket(Principal principal, HttpServletRequest request) {
        return tickets.create(actor(principal), request.getSession(false).getId());
    }
    public record ConversationStart(Long targetUserId) {}
    public record MessageInput(String clientRequestId, String body) {}
    public record ReadPosition(Long readUpToSequence) {}
}
