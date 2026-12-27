package com.dailymarket.catalog.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/** admin.options.save: the whole option library. Groups or choices left out are removed (409 IN_USE when used). */
public record OptionsSaveRequest(@NotNull(message = "Send the option groups.") List<@Valid OptionLibraryGroup> groups) {}