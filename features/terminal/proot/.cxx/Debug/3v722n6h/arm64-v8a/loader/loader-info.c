#include <unistd.h>
#include "arch.h"
#ifdef HAS_POKEDATA_WORKAROUND
const ssize_t offset_to_pokedata_workaround = (ssize_t)(0x00000020000003f8 - 0x0000002000000000);
#endif
