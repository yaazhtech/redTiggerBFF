package com.example.redTiggerBff.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record EventRequest(

        @NotBlank
        String title,

        @NotBlank
        String type,

        @NotBlank
        String date,

        @NotBlank
        String place,

        String description,

        @NotNull
        Boolean membersOnly

) {
}