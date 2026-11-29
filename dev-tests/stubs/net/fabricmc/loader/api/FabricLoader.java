package net.fabricmc.loader.api;
public interface FabricLoader {
  static FabricLoader getInstance(){ return new FabricLoader(){ public java.nio.file.Path getConfigDir(){ return java.nio.file.Path.of("/tmp"); } public java.util.Optional<ModContainer> getModContainer(String id){ return java.util.Optional.empty(); } }; }
  java.nio.file.Path getConfigDir(); java.util.Optional<ModContainer> getModContainer(String id); }
