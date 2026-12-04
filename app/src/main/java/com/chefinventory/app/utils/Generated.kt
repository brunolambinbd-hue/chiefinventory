package com.chefinventory.app.utils

/**
 * Annotation de rétention BINARY permettant d'indiquer à JaCoCo d'exclure la classe, méthode ou propriété
 * du rapport de couverture de code (Filtre natif JaCoCo 0.8.2+ basé sur le nom 'Generated').
 */
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY_GETTER, AnnotationTarget.PROPERTY_SETTER)
annotation class Generated
