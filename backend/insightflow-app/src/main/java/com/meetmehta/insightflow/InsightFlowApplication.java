package com.meetmehta.insightflow;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class InsightFlowApplication {

  public static void main(String[] args) {
    var context = SpringApplication.run(InsightFlowApplication.class, args);
    if (context
        .getBean(org.springframework.boot.ApplicationArguments.class)
        .containsOption("index-glossary")) context.close();
  }
}
