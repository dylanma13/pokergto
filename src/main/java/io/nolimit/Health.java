package io.nolimit;

import org.springframework.web.bind.annotation.*;

@RestController
class Health {
  @GetMapping("/healthz")
  String readiness() {
    return "ok";
  }
}
