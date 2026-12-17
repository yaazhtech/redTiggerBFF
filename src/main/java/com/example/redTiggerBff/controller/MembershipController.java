package com.example.redTiggerBff.controller;



import com.example.redTiggerBff.entity.Member;
import com.example.redTiggerBff.model.RegisterRequest;
import com.example.redTiggerBff.services.MembershipService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/api/membership")
@RequiredArgsConstructor
public class MembershipController {

    private final MembershipService service;

    @CrossOrigin
    @PostMapping("/memberRegistration")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> memberRegistration(@RequestBody RegisterRequest registerRequest) {
        Member m = service.register(registerRequest);
        return Map.of(
                "memberId", m.getMemberId(),
                "status", m.getStatus(),
                "annualFeeEur", m.getAnnualFeeEur());
    }
}
