package org.atom.core.di;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.atom.api.exception.CircularDependencyException;

/**
 * 循环依赖检测器，通过深度优先搜索（DFS）检测依赖图中的循环依赖。
 * <p>
 * Detects circular dependencies in the dependency graph using Depth-First Search (DFS).
 */
public class CircularDependencyDetector {

    private final Map<String, List<String>> dependencyGraph = new HashMap<>();

    /**
     * 向依赖图中添加一条从 {@code from} 到 {@code to} 的依赖边。
     * <p>
     * Adds a dependency edge from {@code from} to {@code to} in the dependency graph.
     *
     * @param from 依赖的源模块名称 / the name of the source module
     * @param to   依赖的目标模块名称 / the name of the target module
     */
    public void addDependency(String from, String to) {
        dependencyGraph.computeIfAbsent(from, k -> new ArrayList<>()).add(to);
        dependencyGraph.putIfAbsent(to, new ArrayList<>());
    }

    /**
     * 验证整个依赖图，如果检测到循环依赖则抛出 {@link CircularDependencyException}。
     * <p>
     * Validates the entire dependency graph, throwing a {@link CircularDependencyException} if a cycle is detected.
     *
     * @throws CircularDependencyException 如果发现循环依赖 / if a circular dependency is detected
     */
    public void validate() {
        Set<String> visited = new HashSet<>();
        Set<String> inStack = new HashSet<>();
        List<String> path = new ArrayList<>();

        for (String node : dependencyGraph.keySet()) {
            if (!visited.contains(node)) {
                detectCycle(node, visited, inStack, path);
            }
        }
    }

    /**
     * 使用深度优先搜索递归检测从指定节点开始的循环依赖。
     * <p>
     * Recursively detects circular dependencies starting from the specified node using DFS.
     * 维护三个关键状态：已访问集合、当前递归栈中的节点集合以及当前搜索路径。
     * 当发现一个已经在当前递归栈中的节点时，说明找到了循环依赖，此时抛出异常。
     *
     * @param node    当前正在检查的节点名称 / the current node being examined
     * @param visited 已经完整遍历过的节点集合，避免重复检查 / set of nodes that have been fully processed to avoid redundant checks
     * @param inStack 当前DFS递归栈中的节点集合，用于检测回边 / set of nodes currently in the DFS recursion stack, used to detect back edges
     * @param path    从起始节点到当前节点的搜索路径，用于构建循环依赖报告 / the search path from start node to current node, used to construct cycle report
     */
    private void detectCycle(String node, Set<String> visited, Set<String> inStack, List<String> path) {
        visited.add(node);
        inStack.add(node);
        path.add(node);

        // 遍历当前节点的所有依赖邻居节点
        for (String neighbor : dependencyGraph.getOrDefault(node, List.of())) {
            // 如果邻居节点未被访问过，则递归检查
            if (!visited.contains(neighbor)) {
                detectCycle(neighbor, visited, inStack, path);
            } else if (inStack.contains(neighbor)) {
                // 发现循环依赖：邻居节点已在当前递归栈中，提取完整的循环路径并抛出异常
                List<String> cyclePath = new ArrayList<>(path.subList(path.indexOf(neighbor), path.size()));
                cyclePath.add(neighbor);
                throw new CircularDependencyException(cyclePath);
            }
        }

        // 回溯：从递归栈和当前路径中移除当前节点
        inStack.remove(node);
        path.remove(path.size() - 1);
    }

// ... existing code ...

}
