variable "account_id" {
  type = string
  validation {
    condition     = can(regex("^[0-9]{12}$", var.account_id))
    error_message = "Specify the intended 12-digit AWS account."
  }
}

variable "operator_ipv4" {
  type = string
  validation {
    condition     = can(cidrnetmask("${var.operator_ipv4}/32"))
    error_message = "Enter one SSH operator IPv4 address without a CIDR suffix."
  }
}

variable "ssh_public_key" {
  type = string
  validation {
    condition     = can(regex("^ssh-rsa [A-Za-z0-9+/=]+( [^\r\n]+)?$", var.ssh_public_key))
    error_message = "Supply an RSA OpenSSH public key."
  }
}

resource "aws_lightsail_key_pair" "operator" {
  name       = "insightflow-operator"
  public_key = var.ssh_public_key
}

resource "aws_lightsail_instance" "demo" {
  name              = "insightflow"
  availability_zone = "ap-southeast-2a"
  blueprint_id      = "ubuntu_24_04"
  bundle_id         = "small_3_2"
  ip_address_type   = "ipv4"
  key_pair_name     = aws_lightsail_key_pair.operator.name
  user_data         = file("${path.module}/bootstrap.sh")
  tags              = { Project = "InsightFlow" }

  lifecycle {
    # Bootstrap runs only at creation. Repair existing hosts in place to preserve the database.
    ignore_changes = [user_data]
  }
}

resource "aws_lightsail_instance_public_ports" "demo" {
  instance_name = aws_lightsail_instance.demo.name

  port_info {
    protocol  = "tcp"
    from_port = 22
    to_port   = 22
    cidrs     = ["${var.operator_ipv4}/32"]
  }
  dynamic "port_info" {
    for_each = [80, 443]
    content {
      protocol  = "tcp"
      from_port = port_info.value
      to_port   = port_info.value
      cidrs     = ["0.0.0.0/0"]
    }
  }
}

resource "aws_lightsail_static_ip" "demo" {
  name = "insightflow-ip"
}

resource "aws_lightsail_static_ip_attachment" "demo" {
  static_ip_name = aws_lightsail_static_ip.demo.name
  instance_name  = aws_lightsail_instance.demo.name
  depends_on     = [aws_lightsail_instance_public_ports.demo]
}

output "public_ipv4" {
  value      = aws_lightsail_static_ip.demo.ip_address
  depends_on = [aws_lightsail_static_ip_attachment.demo]
}
