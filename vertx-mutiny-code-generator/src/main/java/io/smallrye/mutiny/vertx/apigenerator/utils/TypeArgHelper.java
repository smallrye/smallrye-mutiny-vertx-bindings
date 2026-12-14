package io.smallrye.mutiny.vertx.apigenerator.utils;

import java.util.List;
import java.util.Optional;

import com.github.javaparser.resolution.types.ResolvedType;
import com.palantir.javapoet.CodeBlock;
import com.palantir.javapoet.TypeName;

import io.smallrye.mutiny.vertx.TypeArg;
import io.smallrye.mutiny.vertx.apigenerator.analysis.ShimClass;
import io.smallrye.mutiny.vertx.apigenerator.analysis.ShimField;
import io.smallrye.mutiny.vertx.apigenerator.collection.VertxGenClass;
import io.smallrye.mutiny.vertx.apigenerator.collection.VertxGenMethod;
import io.smallrye.mutiny.vertx.apigenerator.shims.DelegateShimModule;
import io.smallrye.mutiny.vertx.apigenerator.types.JavaType;
import io.smallrye.mutiny.vertx.apigenerator.types.TypeDescriber;

/**
 * Builds the {@link TypeArg} expression that converts a bare object of a type into its shim.
 * The first rule that applies gives the result:
 * <ol>
 * <li>Type variable of the method: the {@code __typeArg_n} field of the first parameter that has this variable as
 * type argument {@code n}. The parameter type must be a concrete Vert.x Gen type. If there is no such parameter, the
 * result is {@link TypeArg#unknown()}.</li>
 * <li>Type variable of the shim class: the {@code __typeArg_n} field of the shim for the variable with the same
 * name.</li>
 * <li>Vert.x Gen type: a {@code TypeArg} that calls {@code newInstance}. These rules also give the type args of its
 * type arguments.</li>
 * <li>All other types: {@link TypeArg#unknown()}, which does no conversion.</li>
 * </ol>
 * A {@code null} method is a static context, for example a constant. Only rules 3 and 4 apply there.
 */
public interface TypeArgHelper {

    static CodeBlock typeArgFor(ShimClass shim, VertxGenMethod method, ResolvedType type) {
        return typeArgFor(shim, method, type, 0);
    }

    static CodeBlock typeArgsOf(ShimClass shim, VertxGenMethod method, ResolvedType type) {
        return typeArgsOf(shim, method, type, 0);
    }

    static CodeBlock typeArgsOf(ShimClass shim, ResolvedType type) {
        return typeArgsOf(shim, null, type, 0);
    }

    static boolean needsConversion(ShimClass shim, VertxGenMethod method, ResolvedType type) {
        return shim.isVertxGen(type) || heldTypeArg(shim, method, type).isPresent();
    }

    /**
     * @return the {@code __typeArg_n} expression for the type variable (rules 1 and 2), or empty if there is none
     */
    static Optional<CodeBlock> heldTypeArg(ShimClass shim, VertxGenMethod method, ResolvedType type) {
        if (method == null || !type.isTypeVariable()) {
            return Optional.empty();
        }

        String name = type.asTypeParameter().getName();
        if (method.getTypeParameters().stream().anyMatch(parameter -> parameter.getName().equals(name))) {
            return carriedTypeArg(shim, method, name);
        }

        return shim.getFields().stream()
                .filter(field -> field instanceof DelegateShimModule.TypeVarField)
                .filter(field -> field.getType().asClassOrInterfaceType().getTypeArguments()
                        .map(arguments -> arguments.get(0).asString().equals(name))
                        .orElse(false))
                .map(ShimField::getName)
                .map(field -> CodeBlock.of("$L", field))
                .findFirst();
    }

    private static Optional<CodeBlock> carriedTypeArg(ShimClass shim, VertxGenMethod method, String name) {
        for (VertxGenMethod.ResolvedParameter parameter : method.getParameters()) {
            ResolvedType type = parameter.type();
            if (!shim.isVertxGen(type) || !shim.getVertxGen(type).concrete() || !TypeUtils.isParameterizedType(type)) {
                continue;
            }
            List<ResolvedType> arguments = TypeUtils.getTypeParameters(type);
            for (int i = 0; i < arguments.size(); i++) {
                ResolvedType argument = arguments.get(i);
                if (argument.isTypeVariable() && argument.asTypeParameter().getName().equals(name)) {
                    String field = DelegateShimModule.TypeVarField.nameOf(i);
                    if (parameter.nullable()) {
                        return Optional.of(CodeBlock.of("($L == null ? $T.<$L>unknown() : $L.$L)",
                                parameter.name(), TypeArg.class, name, parameter.name(), field));
                    }
                    return Optional.of(CodeBlock.of("$L.$L", parameter.name(), field));
                }
            }
        }
        return Optional.empty();
    }

    private static CodeBlock typeArgFor(ShimClass shim, VertxGenMethod method, ResolvedType type, int depth) {
        Optional<CodeBlock> held = heldTypeArg(shim, method, type);
        if (held.isPresent()) {
            return held.get();
        }
        if (!shim.isVertxGen(type)) {
            return CodeBlock.of("$T.unknown()", TypeArg.class);
        }

        VertxGenClass gen = shim.getVertxGen(type);
        // Each nesting level needs its own lambda parameter name
        String o = depth == 0 ? "o" : "o" + (depth + 1);
        CodeBlock typeArgs = TypeUtils.isParameterizedType(type)
                ? CodeBlock.of(", $L", typeArgsOf(shim, method, type, depth + 1))
                : CodeBlock.of("");

        return CodeBlock.of("""
                new $T(
                    $L -> $T.newInstance(($T)$L$L),
                    $L -> $L.getDelegate()
                )
                """,
                typeArgTypeName(shim, type),
                o, JavaType.of(gen.getShimClassName()).toTypeName(),
                JavaType.of(type.asReferenceType().getQualifiedName()).toTypeName(), o, typeArgs,
                o, o);
    }

    private static CodeBlock typeArgsOf(ShimClass shim, VertxGenMethod method, ResolvedType type, int depth) {
        List<CodeBlock> typeArgs = TypeUtils.getTypeParameters(type).stream()
                .map(parameter -> typeArgFor(shim, method, parameter, depth))
                .toList();
        return CodeBlock.join(typeArgs, ", ");
    }

    private static TypeName typeArgTypeName(ShimClass shim, ResolvedType type) {
        return JavaType.of(TypeArg.class.getName() + "<" + TypeDescriber.safeDescribeType(shim.convert(type)) + ">")
                .toTypeName();
    }
}
