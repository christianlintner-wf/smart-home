package com.smarthome.gateway.goe.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record GoeStatusDto(Integer car) {}
