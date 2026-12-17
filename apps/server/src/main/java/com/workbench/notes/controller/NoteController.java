package com.workbench.notes.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.workbench.notes.common.ApiResponse;
import com.workbench.notes.dto.NoteDto;
import com.workbench.notes.entity.Note;
import com.workbench.notes.service.NoteService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/notes")
public class NoteController {

    private final NoteService noteService;

    public NoteController(NoteService noteService) {
        this.noteService = noteService;
    }

    @GetMapping
    public ApiResponse<Page<Note>> list(@AuthenticationPrincipal String userId,
                                        @RequestParam(defaultValue = "1") int page,
                                        @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(noteService.list(userId, page, size));
    }

    @GetMapping("/{id}")
    public ApiResponse<Note> get(@AuthenticationPrincipal String userId, @PathVariable String id) {
        return ApiResponse.ok(noteService.get(userId, id));
    }

    @PostMapping
    public ApiResponse<Note> create(@AuthenticationPrincipal String userId,
                                    @Valid @RequestBody NoteDto.CreateReq req) {
        return ApiResponse.ok(noteService.create(userId, req));
    }

    @PutMapping("/{id}")
    public ApiResponse<Note> update(@AuthenticationPrincipal String userId, @PathVariable String id,
                                    @Valid @RequestBody NoteDto.UpdateReq req) {
        return ApiResponse.ok(noteService.update(userId, id, req));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@AuthenticationPrincipal String userId, @PathVariable String id) {
        noteService.delete(userId, id);
        return ApiResponse.ok(null);
    }
}
