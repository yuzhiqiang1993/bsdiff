#ifndef _CONFIG_H
#define _CONFIG_H 1

#define PROJECT_VERSION_FULL "2.0.1"
#define HAVE_INTTYPES_H 1
#define HAVE_STDDEF_H 1
#define HAVE_STDINT_H 1
#define HAVE_STDLIB_H 1
#define HAVE_STRING_H 1
#define HAVE_SYS_TYPES_H 1

#ifndef INLINE
#if defined(_MSC_VER)
#define INLINE __inline
#else
#define INLINE inline
#endif
#endif

#ifdef _MSC_VER
#pragma warning(disable: 4127)
#endif

#endif /* _CONFIG_H */
