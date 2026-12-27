package com.dailymarket.customer.controller;

import com.dailymarket.customer.dto.AdminCustomerDtos.CustomerDetail;
import com.dailymarket.customer.dto.AdminCustomerDtos.CustomerRow;
import com.dailymarket.customer.dto.AdminCustomerDtos.NoteRequest;
import com.dailymarket.customer.dto.AdminCustomerDtos.NoteView;
import com.dailymarket.customer.dto.AdminCustomerDtos.UpdateRequest;
import com.dailymarket.customer.dto.AdminCustomerDtos.UpdateResponse;
import com.dailymarket.customer.service.AdminCustomerService;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.security.Roles;
import com.dailymarket.platform.web.ApiResponse;
import com.dailymarket.platform.web.PageQuery;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** admin.customers.* (except .wallet, which is dm-loyalty-app-service). */
@RestController
@RequestMapping("/admin/customers")
@PreAuthorize(Roles.IS_ADMIN)
public class AdminCustomerController {

    private final AdminCustomerService customers;

    public AdminCustomerController(AdminCustomerService customers) {
        this.customers = customers;
    }

    /** ?q=&status=active|blocked|deleted&from=&to=&page=&pageSize=&sort=createdAt,desc (name, id, updatedAt) */
    @GetMapping
    public ApiResponse<List<CustomerRow>> list(@RequestParam(required = false) String q,
                                               @RequestParam(required = false) String status,
                                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                               PageQuery page) {
        return ApiResponse.page(customers.list(new AdminCustomerService.ListFilter(q, status, from, to), page));
    }

    @GetMapping("/{id}")
    public ApiResponse<CustomerDetail> get(@PathVariable String id) {
        return ApiResponse.of(customers.get(id));
    }

    @PatchMapping("/{id}")
    public ApiResponse<UpdateResponse> update(@PathVariable String id, @Valid @RequestBody UpdateRequest req) {
        return ApiResponse.of(customers.update(id, req));
    }

    @PostMapping("/{id}/notes")
    public ResponseEntity<ApiResponse<NoteView>> addNote(@PathVariable String id, @Valid @RequestBody NoteRequest req, CurrentUser user) {
        NoteView note = customers.addNote(id, req, user);
        return ResponseEntity.created(URI.create("/admin/customers/" + id + "/notes/" + note.index())).body(ApiResponse.of(note));
    }

    @DeleteMapping("/{id}/notes/{index}")
    public ResponseEntity<Void> deleteNote(@PathVariable String id, @PathVariable int index) {
        customers.deleteNote(id, index);
        return ResponseEntity.noContent().build();
    }
}
