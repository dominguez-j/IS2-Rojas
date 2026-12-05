package com.discordia.bis.configuration.vault;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/** Composición reutilizable de los componentes vault, también para contextos aislados de tests. */
@Configuration(proxyBeanMethods = false)
@Import({ConfigVaultImpl.class, SecretVaultImpl.class, ContractVaultImpl.class})
public class VaultConfiguration {}
