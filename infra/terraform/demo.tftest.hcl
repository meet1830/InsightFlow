mock_provider "aws" {}

variables {
  account_id     = "123456789012"
  operator_ipv4  = "192.0.2.15"
  ssh_public_key = "ssh-rsa AAAA fixture"
}

run "single_server" {
  command = apply
  assert {
    condition     = aws_lightsail_instance.demo.availability_zone == "ap-southeast-2a" && aws_lightsail_instance.demo.bundle_id == "small_3_2" && aws_lightsail_instance.demo.ip_address_type == "ipv4"
    error_message = "Expected the IPv4 demo bundle."
  }
  assert {
    condition = length(aws_lightsail_instance_public_ports.demo.port_info) == 3 && alltrue([
      for p in aws_lightsail_instance_public_ports.demo.port_info :
      p.protocol == "tcp" && p.from_port == p.to_port &&
      (p.from_port == 22 ? toset(p.cidrs) == toset(["192.0.2.15/32"]) : contains([80, 443], p.from_port))
    ])
    error_message = "Only the operator may use SSH. Publish only HTTP and HTTPS."
  }
}

run "reject_network" {
  command = plan
  variables { operator_ipv4 = "0.0.0.0/0" }
  expect_failures = [var.operator_ipv4]
}
